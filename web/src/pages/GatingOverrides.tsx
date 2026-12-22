import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { call, client } from '../api/client';
import { ErrorMessage } from '../components/ErrorMessage';
import { useLoad } from '../components/useLoad';

/** The student's gating overrides with a revoke action (S-06.5). */
export function GatingOverrides({ studentId }: { studentId: string }) {
  const { t } = useTranslation();
  const { data, error, reload } = useLoad(
    () => call(client.GET('/students/{id}/gating-overrides', { params: { path: { id: studentId } } })),
    [studentId],
  );
  const [failure, setFailure] = useState<unknown>(null);
  if (error) return <ErrorMessage error={error} />;
  if (!data || data.length === 0) return null;
  const revoke = async (id: string) => {
    setFailure(null);
    try {
      await call(client.POST('/gating-overrides/{id}/revoke', { params: { path: { id } } }));
      await reload();
    } catch (e) {
      setFailure(e);
    }
  };
  return (
    <section className="overrides">
      <h3>{t('gating.overrides')}</h3>
      <ul>
        {data.map((o) => (
          <li key={o.overrideId}>
            <strong>{o.competencyCode}</strong> {o.competencyStatement} — «{o.reason}» ·{' '}
            {new Date(o.validFrom).toLocaleDateString('uk-UA')}
            {o.active ? (
              <>
                {' '}
                <button type="button" onClick={() => void revoke(o.overrideId)}>
                  {t('gating.revoke')}
                </button>
              </>
            ) : (
              <span className="muted"> · {t('gating.revoked')}</span>
            )}
          </li>
        ))}
      </ul>
      {failure !== null && <ErrorMessage error={failure} />}
    </section>
  );
}
