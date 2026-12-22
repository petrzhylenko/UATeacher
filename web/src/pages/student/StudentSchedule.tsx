import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { call, studentClient } from '../../api/client';
import { ErrorMessage } from '../../components/ErrorMessage';
import { ScheduleDays } from '../../components/ScheduleDays';
import { useLoad } from '../../components/useLoad';

/** The student's plan for the next days (E-15). */
export function StudentSchedule() {
  const { t } = useTranslation();
  const { data, error } = useLoad(() => call(studentClient.GET('/schedule')), []);
  return (
    <div>
      <p>
        <Link to="/student">← {t('student.boards')}</Link>
      </p>
      <h2>{t('plan.myTitle')}</h2>
      {error ? <ErrorMessage error={error} /> : null}
      {!data && !error && <p>{t('common.loading')}</p>}
      {data && <ScheduleDays items={data} taskLink={(id) => `/student/tasks/${id}`} />}
    </div>
  );
}
