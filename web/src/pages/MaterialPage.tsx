import { useTranslation } from 'react-i18next';
import { Link, useParams } from 'react-router';
import { api, P } from '../api/client';
import type { MaterialDetail } from '../api/types';
import { ErrorMessage } from '../components/ErrorMessage';
import { useLoad } from '../components/useLoad';

export function MaterialPage() {
  const { id = '' } = useParams();
  const { t } = useTranslation();
  const { data, error } = useLoad(() => api.get<MaterialDetail>(`${P}/materials/${id}`), [id]);
  if (!data) return <ErrorMessage error={error} />;
  const m = data.material;
  return (
    <div>
      <Link to="/materials">{t('common.back')}</Link>
      <h2>
        {m.label} {m.title}
      </h2>
      <p className="muted">
        {t(`materialKind.${m.kind}`)} · {t('common.pages', { first: m.firstPage, last: m.lastPage })}
      </p>
      {data.competencies.length > 0 && (
        <section className="card">
          <h3>{t('materials.competencies')}</h3>
          <ul>
            {data.competencies.map((c) => (
              <li key={c.id}>
                <code>{c.code}</code> {c.statement} <span className="muted">{c.nodePath.join(' / ')}</span>
              </li>
            ))}
          </ul>
        </section>
      )}
      {data.children.map(({ material, textContent }) => (
        <section key={material.id} className="card">
          <h3>{material.title}</h3>
          {material.summary && <p className="muted">{material.summary}</p>}
          <pre className="material-text">{textContent}</pre>
          <img
            className="material-page"
            src={`${P}/document-versions/${material.documentVersionId}/pages/${material.firstPage}`}
            alt={t('common.page', { page: material.firstPage })}
            loading="lazy"
          />
        </section>
      ))}
      {data.children.length === 0 && <pre className="material-text">{data.textContent}</pre>}
    </div>
  );
}
