import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { call, studentClient, type StudentSchemas } from '../../api/client';
import { ErrorMessage } from '../../components/ErrorMessage';
import { useAction } from '../../components/useAction';

/** Student login (ARCH-06 §4.1): the username and password the parent set in onboarding. */
export function StudentLoginPage({
  onLoggedIn,
}: {
  onLoggedIn: (me: StudentSchemas['StudentMeResponse']) => void;
}) {
  const { t } = useTranslation();
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const { run, error, busy } = useAction();
  return (
    <main className="login">
      <form
        className="card edit-form"
        onSubmit={(e) => {
          e.preventDefault();
          void run(async () => {
            const me = await call(studentClient.POST('/auth/login', { body: { username, password } }));
            setPassword('');
            onLoggedIn(me);
          });
        }}
      >
        <h2>{t('auth.studentTitle')}</h2>
        <label>
          {t('auth.username')}
          <input
            autoComplete="username"
            value={username}
            onChange={(e) => setUsername(e.target.value.toLowerCase())}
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
        <ErrorMessage error={error} />
        <button type="submit" className="primary" disabled={busy}>
          {t('auth.login')}
        </button>
      </form>
    </main>
  );
}
