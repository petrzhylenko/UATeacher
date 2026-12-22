import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { call, client } from '../api/client';
import { ErrorMessage } from '../components/ErrorMessage';
import { useLoad } from '../components/useLoad';

/**
 * Why a task is blocked by prerequisites (ARCH-01 §5.3) and the parent's override (T-06.5.3). An override lets the
 * student start the work; it never changes what the student has mastered.
 */
export function TaskGating({ taskId, onUnblocked }: { taskId: string; onUnblocked: () => void }) {
  const { t } = useTranslation();
  const { data, error } = useLoad(
    () => call(client.GET('/tasks/{id}/gating', { params: { path: { id: taskId } } })),
    [taskId],
  );
  const [chosen, setChosen] = useState<string>();
  const [reason, setReason] = useState('');
  const [failure, setFailure] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  if (error) return <ErrorMessage error={error} />;
  if (!data || data.canStart) return null;
  const competencies = [...new Map(data.unmet.map((u) => [u.competencyId, u.competencyCode])).entries()];
  const override = async (competencyId: string) => {
    setBusy(true);
    setFailure(null);
    try {
      await call(
        client.POST('/students/{id}/gating-overrides', {
          params: { path: { id: data.studentId } },
          body: { competencyId, reason: reason.trim() },
        }),
      );
      setChosen(undefined);
      onUnblocked();
    } catch (e) {
      setFailure(e);
    } finally {
      setBusy(false);
    }
  };
  return (
    <section className="gating" aria-labelledby="gating-title">
      <h3 id="gating-title">{t('gating.title')}</h3>
      <p>{t('gating.explain')}</p>
      <ul>
        {data.unmet.map((u) => (
          <li key={`${u.competencyId}-${u.prerequisiteId}`}>
            <strong>{u.prerequisiteCode}</strong> {u.prerequisiteStatement} · {t(`masteryLevel.${u.level}`)}
          </li>
        ))}
      </ul>
      {competencies.map(([id, code]) =>
        chosen === id ? (
          <form
            key={id}
            onSubmit={(e) => {
              e.preventDefault();
              void override(id);
            }}
          >
            <label>
              {t('gating.reason')}
              <input value={reason} maxLength={500} onChange={(e) => setReason(e.target.value)} required />
            </label>
            <button type="submit" disabled={busy || reason.trim() === ''}>
              {t('gating.confirm')}
            </button>
            <button type="button" onClick={() => setChosen(undefined)}>
              {t('common.cancel')}
            </button>
          </form>
        ) : (
          <p key={id}>
            <button type="button" onClick={() => setChosen(id)}>
              {t('gating.override', { code })}
            </button>
          </p>
        ),
      )}
      <p className="muted">{t('gating.note')}</p>
      {failure !== null && <ErrorMessage error={failure} />}
    </section>
  );
}
