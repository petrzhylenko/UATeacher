import { ApiError, call, client, formData } from './client';

describe('API client', () => {
  afterEach(() => vi.unstubAllGlobals());

  it('sends typed requests under the contract base path', async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValue(Response.json([{ id: 's1', code: 'MATH', nameUk: 'Математика' }]));
    vi.stubGlobal('fetch', fetchMock);
    const subjects = await call(client.GET('/subjects'));
    expect(subjects[0]!.code).toBe('MATH');
    const request = fetchMock.mock.calls[0]![0] as Request;
    expect(new URL(request.url).pathname).toBe('/api/parent/subjects');
  });

  it('turns a problem response into ApiError with code and field errors', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        new Response(
          JSON.stringify({
            status: 400,
            code: 'VALIDATION_FAILED',
            errors: [{ field: 'title', code: 'REQUIRED' }],
          }),
          { status: 400, headers: { 'Content-Type': 'application/problem+json' } },
        ),
      ),
    );
    const error = await call(
      client.POST('/curricula', { body: { name: '', kind: 'PARENT_CUSTOM' } as never }),
    ).catch((e: unknown) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status: 400, code: 'VALIDATION_FAILED', errors: [{ field: 'title' }] });
  });

  it('maps a response without a problem body to INTERNAL_ERROR', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response('<html>', { status: 502 })));
    await expect(call(client.GET('/me'))).rejects.toMatchObject({ status: 502, code: 'INTERNAL_ERROR' });
  });

  it('builds multipart bodies from the set fields only', () => {
    const form = formData({ docType: 'TEXTBOOK', gradeFrom: 4, gradeTo: undefined, authors: '' });
    expect([...form.keys()]).toEqual(['docType', 'gradeFrom']);
    expect(form.get('gradeFrom')).toBe('4');
  });
});
