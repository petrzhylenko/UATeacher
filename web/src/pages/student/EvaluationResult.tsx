import { useEffect } from 'react';
import { useTranslation } from 'react-i18next';
import { call, studentClient, type StudentSchemas } from '../../api/client';
import { ErrorMessage } from '../../components/ErrorMessage';
import { useLoad } from '../../components/useLoad';

type Evaluation = StudentSchemas['StudentEvaluationResponse'];
type Item = StudentSchemas['StudentTaskItem'];

export const EVALUATION_POLL_MS = 3000;

/** The result of a submitted attempt (E-07); polls while it is being checked. Never shows answer keys. */
export function EvaluationResult({ attemptId, items }: { attemptId: string; items: Item[] }) {
  const { t } = useTranslation();
  const { data, error, reload } = useLoad(
    () => call(studentClient.GET('/attempts/{id}/evaluation', { params: { path: { id: attemptId } } })),
    [attemptId],
  );
  const pending = data?.status === 'PENDING';
  useEffect(() => {
    if (!pending) return;
    const timer = setInterval(() => void reload(), EVALUATION_POLL_MS);
    return () => clearInterval(timer);
  }, [pending, reload]);

  if (error) return <ErrorMessage error={error} />;
  if (!data) return null;
  if (data.status === 'PENDING')
    return (
      <section className="evaluation" aria-live="polite">
        <p>{t('evaluation.pending')}</p>
      </section>
    );
  if (data.status !== 'COMPLETED')
    return (
      <section className="evaluation">
        <p>{t('evaluation.delayed')}</p>
      </section>
    );
  return <Completed data={data} items={items} />;
}

function Completed({ data, items }: { data: Evaluation; items: Item[] }) {
  const { t } = useTranslation();
  const ordinal = (itemId?: string) => items.find((i) => i.id === itemId)?.ordinal;
  return (
    <section
      className={`evaluation ${data.outcome === 'PASS' ? 'pass' : 'fail'}`}
      aria-labelledby="evaluation-title"
    >
      <h3 id="evaluation-title">
        {t('evaluation.grade', { grade: data.grade12 })} ·{' '}
        {data.outcome === 'PASS' ? t('evaluation.passed') : t('evaluation.failed')}
      </h3>
      <p>{data.explanation}</p>
      <ul className="item-results">
        {data.items.map((r) => (
          <li key={r.itemId} className={r.correct ? 'right' : 'wrong'}>
            {t('evaluation.itemResult', {
              n: ordinal(r.itemId),
              points: Number(r.points),
              max: Number(r.maxPoints),
            })}{' '}
            {r.correct ? '✓' : '✗'}
          </li>
        ))}
      </ul>
      {data.errors.length > 0 && (
        <>
          <h4>{t('evaluation.mistakes')}</h4>
          <ul className="mistakes">
            {data.errors.map((e, i) => (
              <li key={i}>
                <strong>{e.name}</strong>
                {e.quote && (
                  <>
                    : «{e.quote}»{e.correction && <> → «{e.correction}»</>}
                  </>
                )}
                {e.explanation && <p className="muted">{e.explanation}</p>}
              </li>
            ))}
          </ul>
        </>
      )}
    </section>
  );
}
