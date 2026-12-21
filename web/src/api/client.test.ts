import { ApiError, call, client, formData, SESSION_LOST, studentClient } from './client';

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

  it('echoes the XSRF-TOKEN cookie on unsafe requests only', async () => {
    document.cookie = 'XSRF-TOKEN=abc123';
    const fetchMock = vi.fn().mockImplementation(() => Promise.resolve(new Response(null, { status: 204 })));
    vi.stubGlobal('fetch', fetchMock);
    await call(client.POST('/auth/logout'));
    await call(studentClient.GET('/me'));
    const [post, get] = fetchMock.mock.calls.map((c) => c[0] as Request);
    expect(post!.headers.get('X-XSRF-TOKEN')).toBe('abc123');
    expect(new URL(get!.url).pathname).toBe('/api/student/me');
    expect(get!.headers.get('X-XSRF-TOKEN')).toBeNull();
    document.cookie = 'XSRF-TOKEN=; max-age=0';
  });

  it('reports a lost session outside the login steps', async () => {
    const lost = vi.fn();
    window.addEventListener(SESSION_LOST, lost);
    const unauthorized = () =>
      Promise.resolve(
        new Response(JSON.stringify({ status: 401, code: 'UNAUTHENTICATED' }), {
          status: 401,
          headers: { 'Content-Type': 'application/problem+json' },
        }),
      );
    vi.stubGlobal('fetch', vi.fn().mockImplementation(unauthorized));
    await call(client.GET('/me')).catch(() => undefined);
    await call(client.POST('/auth/login', { body: { email: 'a@b.c', password: 'x' } })).catch(
      () => undefined,
    );
    expect(lost).toHaveBeenCalledTimes(1);
    window.removeEventListener(SESSION_LOST, lost);
  });
});
