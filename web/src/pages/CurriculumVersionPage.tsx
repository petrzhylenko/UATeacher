import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useParams } from 'react-router';
import { api, P } from '../api/client';
import type { CurriculumNode, CurriculumVersion } from '../api/types';
import { ErrorMessage } from '../components/ErrorMessage';
import { useLoad } from '../components/useLoad';

export function CurriculumVersionPage() {
  const { id = '' } = useParams();
  const { t } = useTranslation();
  const { data, error, reload } = useLoad(
    () => api.get<CurriculumVersion>(`${P}/curriculum-versions/${id}`),
    [id],
  );
  const [actionError, setActionError] = useState<unknown>();
  const [notice, setNotice] = useState<string>();
  if (!data) return <ErrorMessage error={error} />;
  return (
    <div>
      <Link to="/curricula">{t('common.back')}</Link>
      <h2>
        {data.curriculumName} — {data.editionLabel}{' '}
        <span className="badge">{t(`curriculumStatus.${data.status}`)}</span>
      </h2>
      <p className="muted">{t('curricula.dependencies', { count: data.dependencies.length })}</p>
      <ErrorMessage error={actionError} />
      {notice && <p className="ok">{notice}</p>}
      {data.status === 'DRAFT' && (
        <button
          onClick={() =>
            api.post(`${P}/curriculum-versions/${id}/activate`, { version: data.version }).then(() => {
              setNotice(t('curricula.activated'));
              setActionError(undefined);
              void reload();
            }, setActionError)
          }
        >
          {t('curricula.activate')}
        </button>
      )}
      {data.subjects.map((s) => (
        <section key={s.id} className="card">
          <h3>
            {s.subjectName}{' '}
            {s.gradeFrom === s.gradeTo
              ? t('common.grade', { grade: s.gradeFrom })
              : t('common.grades', { from: s.gradeFrom, to: s.gradeTo })}
          </h3>
          <Tree nodes={s.nodes} />
        </section>
      ))}
    </div>
  );
}

function Tree({ nodes }: { nodes: CurriculumNode[] }) {
  const { t } = useTranslation();
  return (
    <ul className="tree">
      {nodes.map((n) => (
        <li key={n.id}>
          <strong>{n.title}</strong>
          {n.competencies.length > 0 && (
            <ul>
              {n.competencies.map((c) => (
                <li key={c.id}>
                  <code>{c.code}</code> {c.statement}{' '}
                  <span className="muted" title={c.sourceQuote}>
                    {t('curricula.source', { page: c.sourcePage })}
                  </span>
                </li>
              ))}
            </ul>
          )}
          {n.children.length > 0 && <Tree nodes={n.children} />}
        </li>
      ))}
    </ul>
  );
}
