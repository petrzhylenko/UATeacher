import { useEffect } from 'react';
import { useTranslation } from 'react-i18next';
import { ApiError, call, SESSION_LOST, studentClient } from '../../api/client';
import { ErrorMessage } from '../../components/ErrorMessage';
import { useLoad } from '../../components/useLoad';
import { StudentLoginPage } from './StudentLoginPage';

/** The student app (served on the student connector): login, then the home page. Tasks come with E-08. */
export function StudentApp() {
  const { t } = useTranslation();
  const me = useLoad(() => call(studentClient.GET('/me')), []);
  const { reload } = me;
  useEffect(() => {
    const lost = () => void reload();
    window.addEventListener(SESSION_LOST, lost);
    return () => window.removeEventListener(SESSION_LOST, lost);
  }, [reload]);

  if (me.error instanceof ApiError && me.error.status === 401)
    return <StudentLoginPage onLoggedIn={() => void reload()} />;
  if (!me.data) return <ErrorMessage error={me.error} />;
  return (
    <div className="app student">
      <header className="top">
        <h1>{t('student.hello', { name: me.data.firstName })}</h1>
        <button
          type="button"
          onClick={() => void call(studentClient.POST('/auth/logout')).finally(() => void reload())}
        >
          {t('auth.logout')}
        </button>
      </header>
      <main>
        <p>{t('student.gradeLine', { grade: me.data.grade })}</p>
        <p className="muted">{t('student.noTasksYet')}</p>
      </main>
    </div>
  );
}
