import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { call, studentClient } from '../../api/client';
import { KnowledgeMap } from '../../components/KnowledgeMap';

/** The student's own knowledge map (S-06.6). */
export function StudentKnowledge() {
  const { t } = useTranslation();
  return (
    <div>
      <p>
        <Link to="/student">← {t('student.boards')}</Link>
      </p>
      <h2>{t('knowledge.myTitle')}</h2>
      <KnowledgeMap
        scope="me"
        loadMap={() => call(studentClient.GET('/knowledge-map'))}
        loadMastery={(competencyId) =>
          call(studentClient.GET('/competencies/{competencyId}', { params: { path: { competencyId } } }))
        }
      />
    </div>
  );
}
