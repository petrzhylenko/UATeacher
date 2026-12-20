import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { UploadForm } from './UploadForm';

const subjects = [{ id: 's1', code: 'UKR_LANGUAGE', nameUk: 'Українська мова' }];

describe('UploadForm', () => {
  afterEach(() => vi.unstubAllGlobals());

  it('uploads the PDF as multipart with type, subject and grade', async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValue(new Response('{"documentId":"d","documentVersionId":"v"}', { status: 201 }));
    vi.stubGlobal('fetch', fetchMock);
    const onUploaded = vi.fn();
    render(<UploadForm subjects={subjects} onUploaded={onUploaded} />);
    await userEvent.click(screen.getByRole('button', { name: 'Завантажити документ' }));
    await userEvent.upload(
      screen.getByLabelText('PDF-файл'),
      new File(['%PDF-1.7'], 'Мова 4 клас.pdf', { type: 'application/pdf' }),
    );
    await userEvent.selectOptions(screen.getByLabelText('Предмет'), 'UKR_LANGUAGE');
    await userEvent.type(screen.getByLabelText('Клас (від)'), '4');
    await userEvent.click(screen.getByRole('button', { name: 'Завантажити' }));
    await waitFor(() => expect(onUploaded).toHaveBeenCalled());
    const [url, init] = fetchMock.mock.calls[0]!;
    expect(url).toBe('/api/parent/documents');
    const form = init.body as FormData;
    expect(form.get('docType')).toBe('TEXTBOOK');
    expect(form.get('title')).toBe('Мова 4 клас');
    expect(form.get('subjectCode')).toBe('UKR_LANGUAGE');
    expect(form.get('gradeFrom')).toBe('4');
  });

  it('shows the translated problem code', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(new Response('{"status":409,"code":"DUPLICATE_DOCUMENT"}', { status: 409 })),
    );
    render(<UploadForm subjects={subjects} onUploaded={vi.fn()} />);
    await userEvent.click(screen.getByRole('button', { name: 'Завантажити документ' }));
    await userEvent.upload(
      screen.getByLabelText('PDF-файл'),
      new File(['%PDF'], 'a.pdf', { type: 'application/pdf' }),
    );
    await userEvent.selectOptions(screen.getByLabelText('Предмет'), 'UKR_LANGUAGE');
    await userEvent.type(screen.getByLabelText('Клас (від)'), '4');
    await userEvent.click(screen.getByRole('button', { name: 'Завантажити' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Цей файл уже завантажено.');
  });
});
