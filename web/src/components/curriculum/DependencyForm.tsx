import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { call, client, type Schemas } from '../../api/client';
import type { CompetencyView, Dependency } from '../../api/types';
import { ErrorMessage } from '../ErrorMessage';
import { useAction } from '../useAction';
import { useCurriculumEdit } from './CurriculumEditContext';

type Strength = Schemas['DependencyStrength'];

/** Adds a prerequisite; the server rejects cycles and duplicates (ARCH-02 C6). */
export function DependencyForm(props: { competency: CompetencyView; requires: Dependency[] }) {
  const { t } = useTranslation();
  const { competencies, reload } = useCurriculumEdit();
  const { run, error, busy } = useAction(reload);
  const [open, setOpen] = useState(false);
  const [prerequisiteId, setPrerequisiteId] = useState('');
  const [strength, setStrength] = useState<Strength>('REQUIRED');
  if (!open)
    return (
      <button type="button" className="small" onClick={() => setOpen(true)}>
        {t('curricula.addPrerequisite')}
      </button>
    );
  const taken = new Set(props.requires.map((d) => d.prerequisiteId));
  const options = [...competencies.values()]
    .filter((o) => o.id !== props.competency.id && !taken.has(o.id))
    .sort((a, b) => a.code.localeCompare(b.code, 'uk'));
  return (
    <form
      className="edit-form inline"
      onSubmit={async (e) => {
        e.preventDefault();
        const ok = await run(() =>
          call(
            client.POST('/competencies/{id}/dependencies', {
              params: { path: { id: props.competency.id } },
              body: { prerequisiteId, strength },
            }),
          ),
        );
        if (ok) {
          setPrerequisiteId('');
          setOpen(false);
        }
      }}
    >
      <label>
        {t('curricula.prerequisite')}
        <select required value={prerequisiteId} onChange={(e) => setPrerequisiteId(e.target.value)}>
          <option value="" />
          {options.map((o) => (
            <option key={o.id} value={o.id}>
              {o.code} — {o.subjectName}: {o.statement.slice(0, 80)}
            </option>
          ))}
        </select>
      </label>
      <label>
        {t('curricula.strength')}
        <select value={strength} onChange={(e) => setStrength(e.target.value as Strength)}>
          {(['REQUIRED', 'RECOMMENDED'] as const).map((s) => (
            <option key={s} value={s}>
              {t(`strength.${s}`)}
            </option>
          ))}
        </select>
      </label>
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
