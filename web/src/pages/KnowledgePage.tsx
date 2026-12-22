import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { call, client } from '../api/client';
import { ErrorMessage } from '../components/ErrorMessage';
import { KnowledgeMap } from '../components/KnowledgeMap';
import { useLoad } from '../components/useLoad';
import { Diagnostics } from './Diagnostics';
import { GatingOverrides } from './GatingOverrides';

/** The parent's view of a student's knowledge map (S-06.6). Read-only: mastery comes only from evidence (K3). */
export function KnowledgePage() {
  const { t } = useTranslation();
  const students = useLoad(() => call(client.GET('/students')), []);
  const [studentId, setStudentId] = useState<string>();
  const student = students.data?.find((s) => s.studentId === studentId) ?? students.data?.[0];
  if (students.error) return <ErrorMessage error={students.error} />;
  if (!students.data) return <p>{t('common.loading')}</p>;
  if (!student) return <p>{t('tasks.noStudent')}</p>;
  const id = student.studentId;
  return (
    <div>
      <h2>{t('knowledge.title')}</h2>
      {students.data.length > 1 && (
        <label>
          {t('tasks.student')}
          <select value={id} onChange={(e) => setStudentId(e.target.value)}>
            {students.data.map((s) => (
              <option key={s.studentId} value={s.studentId}>
                {s.firstName}
              </option>
            ))}
          </select>
        </label>
      )}
      <KnowledgeMap
        scope={id}
        loadMap={() => call(client.GET('/students/{id}/knowledge-map', { params: { path: { id } } }))}
        loadMastery={(competencyId) =>
          call(
            client.GET('/students/{id}/competencies/{competencyId}', {
              params: { path: { id, competencyId } },
            }),
          )
        }
      />
      <Diagnostics studentId={id} enrollments={student.enrollments} />
      <GatingOverrides studentId={id} />
    </div>
  );
}
