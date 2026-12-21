import { useTranslation } from 'react-i18next';
import { Navigate, NavLink, Route, Routes, useLocation } from 'react-router';
import { call, client } from './api/client';
import { useLoad } from './components/useLoad';
import { CurriculaPage } from './pages/CurriculaPage';
import { CurriculumVersionPage } from './pages/CurriculumVersionPage';
import { DocumentsPage } from './pages/DocumentsPage';
import { MaterialPage } from './pages/MaterialPage';
import { MaterialsPage } from './pages/MaterialsPage';
import { OnboardingPage } from './pages/OnboardingPage';
import { ReviewPage } from './pages/ReviewPage';

export function App() {
  const { t } = useTranslation();
  const me = useLoad(() => call(client.GET('/me')), []);
  const { pathname } = useLocation();
  // a household without a student starts in the onboarding wizard (S-02.5)
  const toWizard = me.data && !me.data.onboardingComplete && pathname !== '/onboarding';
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
        </nav>
      </header>
      <main>
        {toWizard && <Navigate to="/onboarding" replace />}
        <Routes>
          <Route path="/onboarding" element={<OnboardingPage onCompleted={() => void me.reload()} />} />
          <Route path="/" element={<DocumentsPage />} />
          <Route path="/versions/:versionId" element={<ReviewPage />} />
          <Route path="/curricula" element={<CurriculaPage />} />
          <Route path="/curriculum-versions/:id" element={<CurriculumVersionPage />} />
          <Route path="/materials" element={<MaterialsPage />} />
          <Route path="/materials/:id" element={<MaterialPage />} />
        </Routes>
      </main>
    </div>
  );
}
