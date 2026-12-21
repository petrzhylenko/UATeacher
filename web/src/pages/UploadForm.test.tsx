import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { client } from '../api/client';
import { UploadForm } from './UploadForm';

const subjects = [{ id: 's1', code: 'UKR_LANGUAGE', nameUk: 'Українська мова' }];

// jsdom Files cannot pass through Node's Request under Vitest, so the form is checked at the typed client.
const answer = (status: number, body: object) =>
  Promise.resolve({
    data: status < 400 ? body : undefined,
    error: status < 400 ? undefined : body,
    response: new Response(null, { status }),
  }) as never;

async function fillAndSubmit() {
  render(<UploadForm subjects={subjects} onUploaded={vi.fn()} />);
  await userEvent.click(screen.getByRole('button', { name: 'Завантажити документ' }));
  await userEvent.upload(
    screen.getByLabelText('PDF-файл'),
    new File(['%PDF-1.7'], 'Мова 4 клас.pdf', { type: 'application/pdf' }),
  );
  await userEvent.selectOptions(screen.getByLabelText('Предмет'), 'UKR_LANGUAGE');
  await userEvent.type(screen.getByLabelText('Клас (від)'), '4');
  await userEvent.click(screen.getByRole('button', { name: 'Завантажити' }));
}

describe('UploadForm', () => {
  afterEach(() => vi.restoreAllMocks());

  it('uploads the PDF as multipart with type, subject and grade', async () => {
    const post = vi
      .spyOn(client, 'POST')
      .mockImplementation(() => answer(201, { documentId: 'd', documentVersionId: 'v' }));
    await fillAndSubmit();
    await waitFor(() => expect(post).toHaveBeenCalled());
    const [path, init] = post.mock.calls[0]! as unknown as [string, { body: Record<string, unknown> }];
    expect(path).toBe('/documents');
    expect(init.body).toMatchObject({
      docType: 'TEXTBOOK',
      title: 'Мова 4 клас',
      subjectCode: 'UKR_LANGUAGE',
      gradeFrom: 4,
    });
    expect(init.body.file).toBeInstanceOf(File);
  });

  it('shows the translated problem code', async () => {
    vi.spyOn(client, 'POST').mockImplementation(() =>
      answer(409, { status: 409, code: 'DUPLICATE_DOCUMENT' }),
    );
    await fillAndSubmit();
    expect(await screen.findByRole('alert')).toHaveTextContent('Цей файл уже завантажено.');
  });
});
