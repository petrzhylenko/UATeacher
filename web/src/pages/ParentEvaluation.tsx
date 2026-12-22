import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { call, client, type Schemas } from '../api/client';
import { ErrorMessage } from '../components/ErrorMessage';

type Evaluation = Schemas['ParentEvaluationResponse'];
type Item = Schemas['ParentTaskItemResponse'];

/**
 * The evaluation of an attempt as the parent sees it (E-07): grade, criteria, per-item points with the model's
 * justification and quotes, errors, confidence and recheck. No grade editing (A4); after a failed or inconclusive
 * check the parent may ask for another one.
 */
export function ParentEvaluation({
  attemptId,
  evaluation,
  items,
  onRetried,
}: {
  attemptId: string;
  evaluation?: Evaluation;
  items: Item[];
  onRetried: () => void;
}) {
  const { t } = useTranslation();
  const [error, setError] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  if (!evaluation) return <p className="muted">{t('evaluation.notYet')}</p>;
  const e = evaluation;
  const ordinal = (itemId?: string) => items.find((i) => i.id === itemId)?.ordinal;
  const retry = async () => {
    setBusy(true);
    setError(null);
    try {
      await call(client.POST('/attempts/{id}/evaluations', { params: { path: { id: attemptId } } }));
      onRetried();
    } catch (err) {
      setError(err);
    } finally {
      setBusy(false);
    }
  };
  return (
    <div className="parent-evaluation">
      <p>
        <strong>{t(`evaluationStatus.${e.status}`, { defaultValue: e.status })}</strong>
        {e.status === 'COMPLETED' && (
          <>
            {' '}
            · {t('evaluation.grade', { grade: e.grade12 })} ·{' '}
            {t('evaluation.total', { total: Number(e.totalScore) })} ·{' '}
            {e.outcome === 'PASS' ? t('evaluation.passed') : t('evaluation.failed')}
          </>
        )}
      </p>
      <p className="muted">
        {t('evaluation.confidence', { value: Math.round(Number(e.confidence ?? 0) * 100) })}
        {e.rechecked && <> · {t('evaluation.rechecked', { count: e.sampleCount })}</>}
        {e.failureCode && <> · {t('evaluation.failure', { code: e.failureCode })}</>}
      </p>
      {e.explanation && <p>{e.explanation}</p>}
      {e.criteria.length > 0 && (
        <table className="criteria">
          <tbody>
            {e.criteria.map((c) => (
              <tr key={c.code}>
                <td>{c.name}</td>
                <td>
                  {Number(c.points)} / {Number(c.maxPoints)}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      <ul className="item-results">
        {e.items.map((r) => (
          <li key={r.itemId}>
            {t('evaluation.itemResult', {
              n: ordinal(r.itemId),
              points: Number(r.points),
              max: Number(r.maxPoints),
            })}{' '}
            <span className="muted">({t(`scoringMode.${r.source}`)})</span>
            {r.justification && <p>{r.justification}</p>}
            {r.evidenceQuotes && r.evidenceQuotes.length > 0 && (
              <p className="muted">{r.evidenceQuotes.map((q) => `«${q}»`).join(' ')}</p>
            )}
          </li>
        ))}
      </ul>
      {e.errors.length > 0 && (
        <ul className="mistakes">
          {e.errors.map((x, i) => (
            <li key={i}>
              <strong>{x.name}</strong> ({t(`errorSeverity.${x.severity}`)}){x.quote && <>: «{x.quote}»</>}
              {x.correction && <> → «{x.correction}»</>}
            </li>
          ))}
        </ul>
      )}
      {e.retryable && (
        <p>
          <button type="button" onClick={() => void retry()} disabled={busy}>
            {t('evaluation.retry')}
          </button>
        </p>
      )}
      {error !== null && <ErrorMessage error={error} />}
    </div>
  );
}
