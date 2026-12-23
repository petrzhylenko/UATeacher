import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { call, client, type Schemas } from '../api/client';
import { ErrorMessage } from '../components/ErrorMessage';
import { ScheduleDays } from '../components/ScheduleDays';
import { useLoad } from '../components/useLoad';

/** The parent's view of the planner (E-15 first cut): next days, program coverage, manual replan. */
export function PlanPage() {
  const { t } = useTranslation();
  const students = useLoad(() => call(client.GET('/students')), []);
  const [studentId, setStudentId] = useState<string>();
  const student = students.data?.find((s) => s.studentId === studentId) ?? students.data?.[0];
  if (students.error) return <ErrorMessage error={students.error} />;
  if (!students.data) return <p>{t('common.loading')}</p>;
  if (!student) return <p>{t('tasks.noStudent')}</p>;
  return (
    <div>
      <h2>{t('plan.title')}</h2>
      {students.data.length > 1 && (
        <label>
          {t('tasks.student')}
          <select value={student.studentId} onChange={(e) => setStudentId(e.target.value)}>
            {students.data.map((s) => (
              <option key={s.studentId} value={s.studentId}>
                {s.firstName}
              </option>
            ))}
          </select>
        </label>
      )}
      <StudentPlan key={student.studentId} studentId={student.studentId} />
    </div>
  );
}

function StudentPlan({ studentId }: { studentId: string }) {
  const { t } = useTranslation();
  const path = { params: { path: { id: studentId } } };
  const schedule = useLoad(() => call(client.GET('/students/{id}/schedule', path)), [studentId]);
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState<unknown>(null);
  const [notice, setNotice] = useState<string>();
  const replan = async () => {
    setBusy(true);
    setFailure(null);
    setNotice(undefined);
    try {
      const result = await call(client.POST('/students/{id}/plan-runs', path));
      // the earlier run stands (P3): say so, with what this call requested, instead of its counts
      if (result.unchanged)
        setNotice(
          [
            t('plan.unchanged'),
            result.supplyRequested > 0 ? t('plan.supply', { count: result.supplyRequested }) : null,
          ]
            .filter(Boolean)
            .join(' · '),
        );
      await schedule.reload();
    } catch (e) {
      setFailure(e);
    } finally {
      setBusy(false);
    }
  };
  if (schedule.error) return <ErrorMessage error={schedule.error} />;
  if (!schedule.data) return <p>{t('common.loading')}</p>;
  const run = schedule.data.latestRun;
  return (
    <>
      <p>
        <button type="button" onClick={() => void replan()} disabled={busy}>
          {t('plan.replan')}
        </button>{' '}
        {run && (
          <span className="muted">
            {t('plan.lastRun', {
              when: new Date(run.startedAt).toLocaleString('uk-UA'),
              trigger: t(`planTrigger.${run.trigger}`),
            })}
            {run.unscheduledTasks > 0 && <> · {t('plan.unscheduled', { count: run.unscheduledTasks })}</>}
            {run.supplyRequested > 0 && <> · {t('plan.supply', { count: run.supplyRequested })}</>}
          </span>
        )}
      </p>
      {notice && <p className="ok">{notice}</p>}
      {failure !== null && <ErrorMessage error={failure} />}
      {run && run.coverage.length > 0 && <Coverage rows={run.coverage} />}
      <ScheduleDays items={schedule.data.items} taskLink={(id) => `/tasks/${id}`} />
    </>
  );
}

const pct = (v: number) => `${Math.round(Number(v) * 100)}%`;

function Coverage({ rows }: { rows: Schemas['CoverageResponse'][] }) {
  const { t } = useTranslation();
  return (
    <table className="coverage">
      <caption>{t('plan.coverage')}</caption>
      <thead>
        <tr>
          <th>{t('plan.subject')}</th>
          <th>{t('plan.proficient')}</th>
          <th>{t('plan.yearPassed')}</th>
          <th>{t('plan.weeksLeft')}</th>
        </tr>
      </thead>
      <tbody>
        {rows.map((c) => (
          <tr key={c.enrollmentId} className={c.deviation ? 'deviation' : undefined}>
            <td>{c.subjectName}</td>
            <td>
              {c.proficient} / {c.totalCompetencies} ({pct(c.coverageProgress)})
              {c.gaps > 0 && <> · {t('plan.gaps', { count: c.gaps })}</>}
            </td>
            <td>{pct(c.yearProgress)}</td>
            <td>
              {c.weeksLeft}
              {c.deviation && <strong> · {t('plan.behind')}</strong>}
            </td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}
