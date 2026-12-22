import { useTranslation } from 'react-i18next';
import { useEffect } from 'react';
import { Navigate, NavLink, Route, Routes, useLocation } from 'react-router';
import { ApiError, call, client, SESSION_LOST } from './api/client';
import { ErrorMessage } from './components/ErrorMessage';
import { useLoad } from './components/useLoad';
import { CurriculaPage } from './pages/CurriculaPage';
import { CurriculumVersionPage } from './pages/CurriculumVersionPage';
import { DocumentsPage } from './pages/DocumentsPage';
import { LoginPage } from './pages/LoginPage';
import { MaterialPage } from './pages/MaterialPage';
import { MaterialsPage } from './pages/MaterialsPage';
import { OnboardingPage } from './pages/OnboardingPage';
import { ParentChannelPage } from './pages/ParentChannelPage';
import { ReviewPage } from './pages/ReviewPage';
import { KnowledgePage } from './pages/KnowledgePage';
import { PlanPage } from './pages/PlanPage';
import { TaskPage } from './pages/TaskPage';
import { TasksPage } from './pages/TasksPage';
import { StudentApp } from './pages/student/StudentApp';

/** One SPA for both connectors (ARCH-06 §2): /student/* is the student app, everything else the console. */
export function App() {
  const { pathname } = useLocation();
  return pathname.startsWith('/student') ? <StudentApp /> : <ParentConsole />;
}

function ParentConsole() {
  const { t } = useTranslation();
  const me = useLoad(() => call(client.GET('/me')), []);
  const { reload } = me;
  const { pathname } = useLocation();
  useEffect(() => {
    const lost = () => void reload();
    window.addEventListener(SESSION_LOST, lost);
    return () => window.removeEventListener(SESSION_LOST, lost);
  }, [reload]);

  if (me.error instanceof ApiError && me.error.status === 401)
    return <LoginPage onLoggedIn={() => void reload()} />;
  if (!me.data) return <ErrorMessage error={me.error} />;
  // a household without a student starts in the onboarding wizard (S-02.5)
  const toWizard = !me.data.onboardingComplete && pathname !== '/onboarding';
  return (
    <div className="app">
      <header className="top">
        <h1>
          {t('app.title')} <small>{t('app.subtitle')}</small>
        </h1>
        <nav>
          <NavLink to="/" end>
            {t('nav.documents')}
          </NavLink>
          <NavLink to="/curricula">{t('nav.curricula')}</NavLink>
          <NavLink to="/materials">{t('nav.materials')}</NavLink>
          <NavLink to="/tasks">{t('nav.tasks')}</NavLink>
          <NavLink to="/knowledge">{t('nav.knowledge')}</NavLink>
          <NavLink to="/plan">{t('nav.plan')}</NavLink>
          <NavLink to="/telegram">{t('nav.channel')}</NavLink>
        </nav>
        <button
          type="button"
          className="logout"
          onClick={() => void call(client.POST('/auth/logout')).finally(() => void reload())}
        >
          {t('auth.logout')}
        </button>
      </header>
      <main>
        {toWizard && <Navigate to="/onboarding" replace />}
        <Routes>
          <Route path="/onboarding" element={<OnboardingPage onCompleted={() => void reload()} />} />
          <Route path="/" element={<DocumentsPage />} />
          <Route path="/versions/:versionId" element={<ReviewPage />} />
          <Route path="/curricula" element={<CurriculaPage />} />
          <Route path="/curriculum-versions/:id" element={<CurriculumVersionPage />} />
          <Route path="/materials" element={<MaterialsPage />} />
          <Route path="/materials/:id" element={<MaterialPage />} />
          <Route path="/tasks" element={<TasksPage />} />
          <Route path="/tasks/:id" element={<TaskPage />} />
          <Route path="/knowledge" element={<KnowledgePage />} />
          <Route path="/plan" element={<PlanPage />} />
          <Route path="/telegram" element={<ParentChannelPage />} />
        </Routes>
      </main>
    </div>
  );
}
