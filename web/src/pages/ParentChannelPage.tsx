import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { call, client, type Schemas } from '../api/client';
import { ErrorMessage } from '../components/ErrorMessage';
import { useLoad } from '../components/useLoad';

type Pairing = Schemas['PairingCodeResponse'];

/** Telegram binding, sent notifications and daily reports (S-18.1, S-18.2). */
export function ParentChannelPage() {
  const { t } = useTranslation();
  const bindings = useLoad(() => call(client.GET('/channel-bindings')), []);
  const notifications = useLoad(
    () => call(client.GET('/notifications', { params: { query: { limit: 30 } } })),
    [],
  );
  const reports = useLoad(() => call(client.GET('/reports', { params: { query: { limit: 14 } } })), []);
  const [pairing, setPairing] = useState<Pairing>();
  const [failure, setFailure] = useState<unknown>(null);

  const act = async (step: () => Promise<unknown>) => {
    setFailure(null);
    try {
      await step();
    } catch (e) {
      setFailure(e);
    }
  };
  const newCode = () =>
    act(async () => {
      setPairing(await call(client.POST('/telegram/pairing-codes')));
      await bindings.reload();
    });
  const revoke = (id: string) =>
    act(async () => {
      await call(client.DELETE('/channel-bindings/{id}', { params: { path: { id } } }));
      await bindings.reload();
    });

  const verified = bindings.data?.filter((b) => b.status === 'VERIFIED') ?? [];
  return (
    <div className="parent-channel">
      <h2>{t('channel.title')}</h2>
      <p className="muted">{t('channel.hint')}</p>

      <section>
        <h3>{t('channel.bindings')}</h3>
        {bindings.error ? <ErrorMessage error={bindings.error} /> : null}
        {bindings.data && verified.length === 0 && <p className="muted">{t('channel.noBindings')}</p>}
        <ul>
          {verified.map((b) => (
            <li key={b.bindingId}>
              {b.parentName}
              {b.mine && <span className="muted"> · {t('channel.mine')}</span>} ·{' '}
              {new Date(b.verifiedAt ?? b.createdAt).toLocaleDateString('uk-UA')}{' '}
              <button type="button" onClick={() => void revoke(b.bindingId)}>
                {t('channel.revoke')}
              </button>
            </li>
          ))}
        </ul>
        <button type="button" onClick={() => void newCode()}>
          {t('channel.newCode')}
        </button>
        {pairing && (
          <div className="pairing">
            <p>
              {pairing.botUsername
                ? t('channel.sendCodeTo', { bot: `@${pairing.botUsername}` })
                : t('channel.sendCode')}
            </p>
            <p className="code">
              <strong>{pairing.code}</strong>
            </p>
            <p className="muted">
              {t('channel.expires', {
                time: new Date(pairing.expiresAt).toLocaleTimeString('uk-UA', {
                  hour: '2-digit',
                  minute: '2-digit',
                }),
              })}
            </p>
          </div>
        )}
        {failure !== null && <ErrorMessage error={failure} />}
      </section>

      <section>
        <h3>{t('channel.reports')}</h3>
        {reports.error ? <ErrorMessage error={reports.error} /> : null}
        {reports.data?.length === 0 && <p className="muted">{t('channel.noReports')}</p>}
        <ul>
          {reports.data?.map((r) => (
            <ReportItem key={r.reportId} summary={r} />
          ))}
        </ul>
      </section>

      <section>
        <h3>{t('channel.notifications')}</h3>
        {notifications.error ? <ErrorMessage error={notifications.error} /> : null}
        {notifications.data?.length === 0 && <p className="muted">{t('channel.noNotifications')}</p>}
        <ul>
          {notifications.data?.map((n) => (
            <li key={n.notificationId}>
              <span className="muted">
                {new Date(n.createdAt).toLocaleString('uk-UA')} · {n.parentName} ·{' '}
                {t(`notificationStatus.${n.status}`)}
              </span>
              <br />
              {n.body}
            </li>
          ))}
        </ul>
      </section>
    </div>
  );
}

function ReportItem({ summary }: { summary: Schemas['ReportSummaryResponse'] }) {
  const { t } = useTranslation();
  const [text, setText] = useState<string>();
  const [failure, setFailure] = useState<unknown>(null);
  const open = async () => {
    try {
      const r = await call(client.GET('/reports/{id}', { params: { path: { id: summary.reportId } } }));
      setText(r.text);
    } catch (e) {
      setFailure(e);
    }
  };
  return (
    <li>
      {summary.studentName} · {new Date(summary.periodFrom).toLocaleDateString('uk-UA')} ·{' '}
      {t(`reportStatus.${summary.status}`)}{' '}
      {text === undefined && (
        <button type="button" onClick={() => void open()}>
          {t('channel.show')}
        </button>
      )}
      {text !== undefined && <pre className="report-text">{text}</pre>}
      {failure !== null && <ErrorMessage error={failure} />}
    </li>
  );
}
