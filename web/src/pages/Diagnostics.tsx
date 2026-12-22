import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { call, client, type Schemas } from '../api/client';
import { ErrorMessage } from '../components/ErrorMessage';
import { useLoad } from '../components/useLoad';

type Enrollment = Schemas['StudentEnrollmentResponse'];

/** The student's diagnostics, with start/restart per active subject (S-07.6). */
export function Diagnostics({ studentId, enrollments }: { studentId: string; enrollments: Enrollment[] }) {
  const { t } = useTranslation();
  const { data, error, reload } = useLoad(
    () => call(client.GET('/students/{id}/diagnostics', { params: { path: { id: studentId } } })),
    [studentId],
  );
  const [failure, setFailure] = useState<unknown>(null);
  if (error) return <ErrorMessage error={error} />;
  if (!data) return null;
  const active = enrollments.filter((e) => e.status === 'ACTIVE');
  const start = async (enrollmentId: string) => {
    setFailure(null);
    try {
      await call(
        client.POST('/students/{id}/diagnostics', {
          params: { path: { id: studentId } },
          body: { enrollmentId },
        }),
      );
      await reload();
    } catch (e) {
      setFailure(e);
    }
  };
  return (
    <section className="diagnostics">
      <h3>{t('diagnostic.parentTitle')}</h3>
      <p className="muted">{t('diagnostic.parentHint')}</p>
      {active.map((e) => {
        const open = data.some((s) => s.enrollmentId === e.enrollmentId && s.status === 'IN_PROGRESS');
        return (
          <button key={e.enrollmentId} type="button" onClick={() => void start(e.enrollmentId)}>
            {t(open ? 'diagnostic.restart' : 'diagnostic.start', { subject: e.subjectName })}
          </button>
        );
      })}
      {failure !== null && <ErrorMessage error={failure} />}
      <ul>
        {data.map((s) => (
          <li key={s.sessionId}>
            <strong>{s.subjectName}</strong> · {t(`diagnosticStatus.${s.status}`)} ·{' '}
            {t('diagnostic.answered', {
              answered: s.itemsAnswered,
              total: s.itemBudget,
              passed: s.itemsPassed,
            })}{' '}
            · {new Date(s.startedAt).toLocaleDateString('uk-UA')}
            {s.failureCode && <span className="muted"> · {t('diagnostic.stalled')}</span>}
            {s.competencies.length > 0 && (
              <ul>
                {s.competencies.map((c) => (
                  <li key={c.competencyId}>
                    {c.code} {c.statement} — {t(`diagnosticVerdict.${c.verdict}`)} (
                    {c.results.map((r) => (r ? '✓' : '✗')).join(' ')})
                  </li>
                ))}
              </ul>
            )}
          </li>
        ))}
      </ul>
    </section>
  );
}
