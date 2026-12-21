import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { call, client } from '../../api/client';
import { ErrorMessage } from '../ErrorMessage';
import { useAction } from '../useAction';
import { useCurriculumEdit } from './CurriculumEditContext';

/**
 * Adds a competency by hand. Like extracted ones it must point to its source (document, page, quote): the
 * parent can always trace a learning outcome back to an official text (ARCH-02 CT1).
 */
export function CompetencyForm(props: { nodeId: string; gradeFrom: number; gradeTo: number }) {
  const { t } = useTranslation();
  const { version, documents, reload } = useCurriculumEdit();
  const defaultSource =
    documents.find((d) => d.latestVersion.id === version.sourceDocumentVersionId)?.latestVersion.id ??
    documents[0]?.latestVersion.id ??
    '';
  const [open, setOpen] = useState(false);
  const [code, setCode] = useState('');
  const [statement, setStatement] = useState('');
  const [grade, setGrade] = useState(String(props.gradeFrom));
  const [source, setSource] = useState(defaultSource);
  const [page, setPage] = useState('');
  const [quote, setQuote] = useState('');
  const { run, error, busy } = useAction(reload);
  if (!open)
    return (
      <button type="button" className="small" onClick={() => setOpen(true)}>
        {t('curricula.addCompetency')}
      </button>
    );
  if (documents.length === 0) return <p className="warn">{t('curricula.noDocuments')}</p>;
  return (
    <form
      className="edit-form"
      onSubmit={async (e) => {
        e.preventDefault();
        const ok = await run(() =>
          call(
            client.POST('/curriculum-nodes/{id}/competencies', {
              params: { path: { id: props.nodeId } },
              body: {
                code: code.trim() || undefined,
                statement: statement.trim(),
                grade: Number(grade),
                sourceDocumentVersionId: source,
                sourcePage: Number(page),
                sourceQuote: quote.trim(),
              },
            }),
          ),
        );
        if (ok) {
          setCode('');
          setStatement('');
          setPage('');
          setQuote('');
          setOpen(false);
        }
      }}
    >
      <div className="row">
        <label>
          {t('curricula.code')}
          <input maxLength={100} value={code} onChange={(e) => setCode(e.target.value)} />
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
          rows={2}
          value={statement}
          onChange={(e) => setStatement(e.target.value)}
        />
      </label>
      <div className="row">
        <label>
          {t('curricula.sourceDocument')}
          <select required value={source} onChange={(e) => setSource(e.target.value)}>
            {documents.map((d) => (
              <option key={d.latestVersion.id} value={d.latestVersion.id}>
                {d.title}
              </option>
            ))}
          </select>
        </label>
        <label>
          {t('curricula.sourcePage')}
          <input type="number" required min={1} value={page} onChange={(e) => setPage(e.target.value)} />
        </label>
      </div>
      <label>
        {t('curricula.sourceQuote')}
        <textarea
          required
          maxLength={4000}
          rows={2}
          value={quote}
          onChange={(e) => setQuote(e.target.value)}
        />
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
