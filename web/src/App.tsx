import { useTranslation } from 'react-i18next';
import { NavLink, Route, Routes } from 'react-router';
import { CurriculaPage } from './pages/CurriculaPage';
import { CurriculumVersionPage } from './pages/CurriculumVersionPage';
import { DocumentsPage } from './pages/DocumentsPage';
import { MaterialPage } from './pages/MaterialPage';
import { MaterialsPage } from './pages/MaterialsPage';
import { ReviewPage } from './pages/ReviewPage';

export function App() {
  const { t } = useTranslation();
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
        <Routes>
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
