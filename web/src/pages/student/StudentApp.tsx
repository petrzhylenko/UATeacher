import { useEffect } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, Route, Routes } from 'react-router';
import { ApiError, call, SESSION_LOST, studentClient } from '../../api/client';
import { ErrorMessage } from '../../components/ErrorMessage';
import { useLoad } from '../../components/useLoad';
import { StudentBoard, StudentBoards } from './StudentBoards';
import { DiagnosticBanner, StudentDiagnostic } from './StudentDiagnostic';
import { StudentLoginPage } from './StudentLoginPage';
import { StudentAttempt } from './StudentAttempt';
import { StudentKnowledge } from './StudentKnowledge';
import { StudentSchedule } from './StudentSchedule';
import { StudentTask } from './StudentTask';

/** The student app (served on the student connector): login, then the subject boards and tasks (E-08). */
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
        <nav>
          <Link to="/student">{t('student.boards')}</Link>
          <Link to="/student/schedule">{t('student.schedule')}</Link>
          <Link to="/student/knowledge">{t('student.knowledge')}</Link>
        </nav>
        <button
          type="button"
          onClick={() => void call(studentClient.POST('/auth/logout')).finally(() => void reload())}
        >
          {t('auth.logout')}
        </button>
      </header>
      <main>
        <p className="muted">{t('student.gradeLine', { grade: me.data.grade })}</p>
        <Routes>
          <Route path="/student/boards/:id" element={<StudentBoard />} />
          <Route path="/student/tasks/:id" element={<StudentTask />} />
          <Route path="/student/attempts/:id" element={<StudentAttempt />} />
          <Route path="/student/knowledge" element={<StudentKnowledge />} />
          <Route path="/student/schedule" element={<StudentSchedule />} />
          <Route path="/student/diagnostic" element={<StudentDiagnostic />} />
          <Route
            path="*"
            element={
              <>
                <DiagnosticBanner />
                <StudentBoards emptyText={t('student.noTasksYet')} />
              </>
            }
          />
        </Routes>
      </main>
    </div>
  );
}
