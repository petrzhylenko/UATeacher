import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { call, client } from '../../api/client';
import type { CompetencyView } from '../../api/types';
import { ConfirmButton } from '../ConfirmButton';
import { ErrorMessage } from '../ErrorMessage';
import { useAction } from '../useAction';
import { DependencyForm } from './DependencyForm';
import { useCurriculumEdit } from './CurriculumEditContext';

/** One learning outcome: its text and source, its prerequisites and, in an editable draft, its edit controls. */
export function CompetencyItem(props: { competency: CompetencyView; gradeFrom: number; gradeTo: number }) {
  const c = props.competency;
  const { t } = useTranslation();
  const { version, competencies, reload } = useCurriculumEdit();
  const { run, error, busy } = useAction(reload);
  const [editing, setEditing] = useState(false);
  const requires = version.dependencies.filter((d) => d.competencyId === c.id);
  return (
    <li className="competency" data-testid="competency">
      {editing ? (
        <CompetencyEditForm {...props} onClose={() => setEditing(false)} />
      ) : (
        <>
          <code>{c.code}</code> {c.statement}{' '}
          <span className="muted">{t('common.grade', { grade: c.grade })}</span>{' '}
          <span className="muted" title={c.sourceQuote}>
            {t('curricula.source', { page: c.sourcePage })}
          </span>
          {version.editable && (
            <span className="actions">
              <button type="button" className="small" onClick={() => setEditing(true)}>
                {t('curricula.edit')}
              </button>
              <ConfirmButton
                label={t('curricula.delete')}
                question={t('curricula.confirmDelete', { name: c.code })}
                disabled={busy}
                onConfirm={() =>
                  void run(() =>
                    call(client.DELETE('/competencies/{id}', { params: { path: { id: c.id } } })),
                  )
                }
              />
            </span>
          )}
        </>
      )}
      {requires.length > 0 && (
        <div className="requires">
          {t('curricula.requires')}{' '}
          {requires.map((d) => {
            const prerequisite = competencies.get(d.prerequisiteId);
            return (
              <span key={d.id} className="chip" title={prerequisite?.statement}>
                <code>{prerequisite?.code ?? '?'}</code>{' '}
                <span className="muted">{t(`strength.${d.strength}`)}</span>
                {version.editable && (
                  <button
                    type="button"
                    className="small"
                    aria-label={t('curricula.removeDependency')}
                    title={t('curricula.removeDependency')}
                    disabled={busy}
                    onClick={() =>
                      void run(() =>
                        call(
                          client.DELETE('/competency-dependencies/{id}', { params: { path: { id: d.id } } }),
                        ),
                      )
                    }
                  >
                    ×
                  </button>
                )}
              </span>
            );
          })}
        </div>
      )}
      {version.editable && !editing && <DependencyForm competency={c} requires={requires} />}
      <ErrorMessage error={error} />
    </li>
  );
}

function CompetencyEditForm(props: {
  competency: CompetencyView;
  gradeFrom: number;
  gradeTo: number;
  onClose: () => void;
}) {
  const c = props.competency;
  const { t } = useTranslation();
  const { reload } = useCurriculumEdit();
  const { run, error, busy } = useAction(reload);
  const [code, setCode] = useState(c.code);
  const [statement, setStatement] = useState(c.statement);
  const [grade, setGrade] = useState(String(c.grade));
  return (
    <form
      className="edit-form"
      onSubmit={async (e) => {
        e.preventDefault();
        const ok = await run(() =>
          call(
            client.PATCH('/competencies/{id}', {
              params: { path: { id: c.id } },
              body: { code: code.trim(), statement: statement.trim(), grade: Number(grade) },
            }),
          ),
        );
        if (ok) props.onClose();
      }}
    >
      <div className="row">
        <label>
          {t('curricula.codeShort')}
          <input required maxLength={100} value={code} onChange={(e) => setCode(e.target.value)} />
        </label>
        <label>
          {t('curricula.grade')}
          <input
            type="number"
            required
            min={props.gradeFrom}
            max={props.gradeTo}
            value={grade}
            onChange={(e) => setGrade(e.target.value)}
          />
        </label>
      </div>
      <label>
        {t('curricula.statement')}
        <textarea
          required
          maxLength={4000}
          value={statement}
          onChange={(e) => setStatement(e.target.value)}
        />
      </label>
      <ErrorMessage error={error} />
      <button type="submit" disabled={busy}>
        {t('common.save')}
      </button>
      <button type="button" onClick={props.onClose}>
        {t('common.cancel')}
      </button>
    </form>
  );
}
