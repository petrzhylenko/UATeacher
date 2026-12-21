import { useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';
import QRCode from 'qrcode';
import { call, client, type Schemas } from '../api/client';
import { ErrorMessage } from '../components/ErrorMessage';
import { useAction } from '../components/useAction';

type Step =
  | { kind: 'password' }
  | { kind: 'totp'; challengeId: string }
  | { kind: 'setup'; challengeId: string; secret?: string; otpauthUri?: string };

/**
 * Parent login (ARCH-06 §4.2): e-mail and password, then the authenticator code. At the first login the
 * authenticator app is set up here: scan the QR code, then confirm with its first code.
 */
export function LoginPage({ onLoggedIn }: { onLoggedIn: (me: Schemas['MeResponse']) => void }) {
  const { t } = useTranslation();
  const [step, setStep] = useState<Step>({ kind: 'password' });
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [code, setCode] = useState('');
  const [qr, setQr] = useState<string>();
  const { run, error, busy } = useAction();

  const setupUri = step.kind === 'setup' ? step.otpauthUri : undefined;
  useEffect(() => {
    if (!setupUri) return;
    let alive = true;
    void QRCode.toDataURL(setupUri, { margin: 1, width: 220 }).then((url) => {
      if (alive) setQr(url);
    });
    return () => {
      alive = false;
    };
  }, [setupUri]);

  const submit = () =>
    void run(async () => {
      if (step.kind === 'password') {
        const c = await call(client.POST('/auth/login', { body: { email, password } }));
        setPassword('');
        if (c.totpSetupRequired) {
          const s = await call(client.POST('/auth/totp-setup', { body: { challengeId: c.challengeId } }));
          setStep({ kind: 'setup', challengeId: c.challengeId, ...s });
        } else setStep({ kind: 'totp', challengeId: c.challengeId });
        return;
      }
      const path = step.kind === 'setup' ? '/auth/totp-setup/confirm' : '/auth/totp';
      const me = await call(
        client.POST(path, { body: { challengeId: step.challengeId, code: code.trim() } }),
      );
      onLoggedIn(me);
    }).then((ok) => {
      if (!ok && step.kind !== 'password') setCode('');
    });

  return (
    <main className="login">
      <form
        className="card edit-form"
        onSubmit={(e) => {
          e.preventDefault();
          submit();
        }}
      >
        <h2>{t('auth.parentTitle')}</h2>
        {step.kind === 'password' && (
          <>
            <label>
              {t('auth.email')}
              <input
                type="email"
                autoComplete="username"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
              />
            </label>
            <label>
              {t('auth.password')}
              <input
                type="password"
                autoComplete="current-password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
              />
            </label>
          </>
        )}
        {step.kind === 'setup' && (
          <>
            <p>{t('auth.setupIntro')}</p>
            {qr && <img className="qr" src={qr} alt={t('auth.qrAlt')} />}
            <p className="muted">
              {t('auth.manualSecret')} <code>{step.secret}</code>
            </p>
          </>
        )}
        {step.kind !== 'password' && (
          <label>
            {t('auth.code')}
            <input
              inputMode="numeric"
              autoComplete="one-time-code"
              maxLength={6}
              value={code}
              onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))}
              autoFocus
            />
          </label>
        )}
        <ErrorMessage error={error} />
        <div className="row">
          {step.kind !== 'password' && (
            <button type="button" onClick={() => setStep({ kind: 'password' })}>
              {t('onboarding.back')}
            </button>
          )}
          <button type="submit" className="primary" disabled={busy}>
            {step.kind === 'password' ? t('auth.next') : t('auth.login')}
          </button>
        </div>
      </form>
    </main>
  );
}
