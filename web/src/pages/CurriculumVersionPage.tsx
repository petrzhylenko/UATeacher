import { useMemo, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useParams } from 'react-router';
import { call, client } from '../api/client';
import type { CurriculumVersion } from '../api/types';
import { ErrorMessage } from '../components/ErrorMessage';
import { useAction } from '../components/useAction';
import { useLoad } from '../components/useLoad';
import {
  type CompetencyOption,
  type CurriculumEdit,
  CurriculumEditContext,
} from '../components/curriculum/CurriculumEditContext';
import { NodeForm } from '../components/curriculum/NodeForm';
import { NodeList } from '../components/curriculum/NodeItem';
import { SubjectForm } from '../components/curriculum/SubjectForm';

/** A curriculum version as a tree; a draft of the household's own curriculum is edited in place (S-03.1). */
export function CurriculumVersionPage() {
  const { id = '' } = useParams();
  const { t } = useTranslation();
  const { data, error, reload } = useLoad(
    () => call(client.GET('/curriculum-versions/{id}', { params: { path: { id } } })),
    [id],
  );
  const editable = data?.editable ?? false;
  const documents = useLoad(
    () => (editable ? call(client.GET('/documents')) : Promise.resolve([])),
    [editable],
  );
  const subjects = useLoad(
    () => (editable ? call(client.GET('/subjects')) : Promise.resolve([])),
    [editable],
  );
  const [notice, setNotice] = useState<string>();
  const activation = useAction(reload);
  const context = useMemo<CurriculumEdit | null>(
    () =>
      data
        ? { version: data, competencies: competencyIndex(data), documents: documents.data ?? [], reload }
        : null,
    [data, documents.data, reload],
  );
  if (!data || !context) return <ErrorMessage error={error} />;
  return (
    <CurriculumEditContext.Provider value={context}>
      <Link to="/curricula">{t('common.back')}</Link>
      <h2>
        {data.curriculumName} — {data.editionLabel}{' '}
        <span className="badge">{t(`curriculumStatus.${data.status}`)}</span>
      </h2>
      <p className="muted">{t('curricula.dependencies', { count: data.dependencies.length })}</p>
      {!editable && <p className="muted">{t('curricula.readOnly')}</p>}
      <ErrorMessage error={error ?? activation.error} />
      {notice && <p className="ok">{notice}</p>}
      {data.status === 'DRAFT' && editable && (
        <button
          disabled={activation.busy}
          onClick={async () => {
            const ok = await activation.run(() =>
              call(
                client.POST('/curriculum-versions/{id}/activate', {
                  params: { path: { id } },
                  body: { version: data.version },
                }),
              ),
            );
            if (ok) setNotice(t('curricula.activated'));
          }}
        >
          {t('curricula.activate')}
        </button>
      )}
      {data.subjects.map((s) => {
        const scope = { curriculumSubjectId: s.id, gradeFrom: s.gradeFrom, gradeTo: s.gradeTo };
        return (
          <section key={s.id} className="card">
            <h3>
              {s.subjectName}{' '}
              {s.gradeFrom === s.gradeTo
                ? t('common.grade', { grade: s.gradeFrom })
                : t('common.grades', { from: s.gradeFrom, to: s.gradeTo })}
            </h3>
            <NodeList nodes={s.nodes} scope={scope} />
            {editable && <NodeForm curriculumSubjectId={s.id} label={t('curricula.addNode')} />}
          </section>
        );
      })}
      {editable && <SubjectForm subjects={subjects.data ?? []} />}
    </CurriculumEditContext.Provider>
  );
}

function competencyIndex(version: CurriculumVersion): Map<string, CompetencyOption> {
  const index = new Map<string, CompetencyOption>();
  const walk = (subjectName: string, nodes: CurriculumVersion['subjects'][number]['nodes']) => {
    for (const n of nodes) {
      for (const c of n.competencies) index.set(c.id, { ...c, subjectName });
      walk(subjectName, n.children);
    }
  };
  for (const s of version.subjects) walk(s.subjectName, s.nodes);
  return index;
}
