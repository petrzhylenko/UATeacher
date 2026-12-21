import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { call, client } from '../../api/client';
import type { Subject } from '../../api/types';
import { ErrorMessage } from '../ErrorMessage';
import { useAction } from '../useAction';
import { useCurriculumEdit } from './CurriculumEditContext';

export function SubjectForm({ subjects }: { subjects: Subject[] }) {
  const { t } = useTranslation();
  const { version, reload } = useCurriculumEdit();
  const [open, setOpen] = useState(false);
  const [subjectCode, setSubjectCode] = useState('');
  const [gradeFrom, setGradeFrom] = useState('');
  const [gradeTo, setGradeTo] = useState('');
  const { run, error, busy } = useAction(reload);
  if (!open) return <button onClick={() => setOpen(true)}>{t('curricula.addSubject')}</button>;
  return (
    <form
      className="card edit-form"
      onSubmit={async (e) => {
        e.preventDefault();
        const ok = await run(() =>
          call(
            client.POST('/curriculum-versions/{id}/subjects', {
              params: { path: { id: version.id } },
              body: { subjectCode, gradeFrom: Number(gradeFrom), gradeTo: Number(gradeTo || gradeFrom) },
            }),
          ),
        );
        if (ok) setOpen(false);
      }}
    >
      <label>
        {t('curricula.subject')}
        <select required value={subjectCode} onChange={(e) => setSubjectCode(e.target.value)}>
          <option value="" />
          {subjects.map((s) => (
            <option key={s.code} value={s.code}>
              {s.nameUk}
            </option>
          ))}
        </select>
      </label>
      <div className="row">
        <label>
          {t('curricula.gradeFrom')}
          <input
            type="number"
            min={1}
            max={12}
            required
            value={gradeFrom}
            onChange={(e) => setGradeFrom(e.target.value)}
          />
        </label>
        <label>
          {t('curricula.gradeTo')}
          <input
            type="number"
            min={1}
            max={12}
            value={gradeTo}
            onChange={(e) => setGradeTo(e.target.value)}
          />
        </label>
      </div>
      <ErrorMessage error={error} />
      <button type="submit" disabled={busy}>
        {t('curricula.add')}
      </button>
      <button type="button" onClick={() => setOpen(false)}>
        {t('common.cancel')}
      </button>
    </form>
  );
}
