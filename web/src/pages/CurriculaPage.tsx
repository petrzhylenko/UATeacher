import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { api, P } from '../api/client';
import type { CurriculumSummary } from '../api/types';
import { ErrorMessage } from '../components/ErrorMessage';
import { useLoad } from '../components/useLoad';

export function CurriculaPage() {
  const { t } = useTranslation();
  const { data, error } = useLoad(() => api.get<CurriculumSummary[]>(`${P}/curricula`), []);
  return (
    <div>
      <h2>{t('curricula.title')}</h2>
      <ErrorMessage error={error} />
      {data && data.length === 0 && <p>{t('curricula.empty')}</p>}
      {data?.map((c) => (
        <section key={c.id} className="card">
          <h3>{c.name}</h3>
          <ul>
            {c.versions.map((v) => (
              <li key={v.id}>
                <Link to={`/curriculum-versions/${v.id}`}>{v.editionLabel}</Link>{' '}
                <span className="badge">{t(`curriculumStatus.${v.status}`)}</span>{' '}
                <span className="muted">{t('curricula.competencies', { count: v.competencyCount })}</span>
              </li>
            ))}
          </ul>
        </section>
      ))}
    </div>
  );
}
