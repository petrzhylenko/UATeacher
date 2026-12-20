import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { api, P } from '../api/client';
import type { DocType, Subject } from '../api/types';
import { ErrorMessage } from '../components/ErrorMessage';

const TYPES: DocType[] = ['PROGRAM', 'TEXTBOOK', 'WORKBOOK', 'READER', 'OTHER'];

export function UploadForm({ subjects, onUploaded }: { subjects: Subject[]; onUploaded: () => void }) {
  const { t } = useTranslation();
  const [open, setOpen] = useState(false);
  const [file, setFile] = useState<File>();
  const [docType, setDocType] = useState<DocType>('TEXTBOOK');
  const [title, setTitle] = useState('');
  const [subjectCode, setSubjectCode] = useState('');
  const [gradeFrom, setGradeFrom] = useState('');
  const [gradeTo, setGradeTo] = useState('');
  const [authors, setAuthors] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>();
  const [done, setDone] = useState(false);

  if (!open) return <button onClick={() => setOpen(true)}>{t('documents.upload')}</button>;
  const needsSubject = docType !== 'OTHER';
  return (
    <form
      className="card upload"
      onSubmit={async (e) => {
        e.preventDefault();
        if (!file) return;
        const form = new FormData();
        form.append('file', file);
        form.append('docType', docType);
        form.append('title', title || file.name.replace(/\.pdf$/i, ''));
        if (subjectCode) form.append('subjectCode', subjectCode);
        if (gradeFrom) form.append('gradeFrom', gradeFrom);
        if (gradeTo) form.append('gradeTo', gradeTo);
        if (authors) form.append('authors', authors);
        setBusy(true);
        setError(undefined);
        try {
          await api.post(`${P}/documents`, form);
          setDone(true);
          setOpen(false);
          onUploaded();
        } catch (err) {
          setError(err);
        } finally {
          setBusy(false);
        }
      }}
    >
      <h3>{t('documents.upload')}</h3>
      {done && <p className="ok">{t('documents.uploaded')}</p>}
      <label>
        {t('documents.file')}
        <input type="file" accept="application/pdf" onChange={(e) => setFile(e.target.files?.[0])} />
      </label>
      <label>
        {t('documents.type')}
        <select value={docType} onChange={(e) => setDocType(e.target.value as DocType)}>
          {TYPES.map((x) => (
            <option key={x} value={x}>
              {t(`docType.${x}`)}
            </option>
          ))}
        </select>
      </label>
      <label>
        {t('documents.docTitle')}
        <input value={title} onChange={(e) => setTitle(e.target.value)} maxLength={300} />
      </label>
      <label>
        {t('documents.subject')}
        <select value={subjectCode} onChange={(e) => setSubjectCode(e.target.value)} required={needsSubject}>
          <option value="">{t('documents.chooseSubject')}</option>
          {subjects.map((s) => (
            <option key={s.code} value={s.code}>
              {s.nameUk}
            </option>
          ))}
        </select>
      </label>
      <label>
        {t('documents.gradeFrom')}
        <input
          type="number"
          min={1}
          max={12}
          value={gradeFrom}
          onChange={(e) => setGradeFrom(e.target.value)}
          required={needsSubject}
        />
      </label>
      <label>
        {t('documents.gradeTo')}
        <input type="number" min={1} max={12} value={gradeTo} onChange={(e) => setGradeTo(e.target.value)} />
      </label>
      <label>
        {t('documents.authors')}
        <input value={authors} onChange={(e) => setAuthors(e.target.value)} />
      </label>
      <ErrorMessage error={error} />
      <button type="submit" disabled={busy || !file}>
        {busy ? t('documents.uploading') : t('documents.submit')}
      </button>
      <button type="button" onClick={() => setOpen(false)}>
        {t('common.cancel')}
      </button>
    </form>
  );
}
