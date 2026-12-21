import { useTranslation } from 'react-i18next';
import { Link, useSearchParams } from 'react-router';
import { call, client } from '../api/client';
import { ErrorMessage } from '../components/ErrorMessage';
import { useLoad } from '../components/useLoad';

export function MaterialsPage() {
  const { t } = useTranslation();
  const [params, setParams] = useSearchParams();
  const subjects = useLoad(() => call(client.GET('/subjects')), []);
  const query = params.toString();
  const { data, error } = useLoad(
    () =>
      call(
        client.GET('/materials', {
          params: {
            query: {
              subjectCode: params.get('subjectCode') || undefined,
              grade: params.get('grade') ? Number(params.get('grade')) : undefined,
              document: params.get('document') || undefined,
            },
          },
        }),
      ),
    [query],
  );
  const set = (k: string, v: string) => {
    const next = new URLSearchParams(params);
    if (v) next.set(k, v);
    else next.delete(k);
    setParams(next);
  };
  return (
    <div>
      <h2>{t('materials.title')}</h2>
      <div className="toolbar">
        <label>
          {t('materials.subject')}
          <select
            value={params.get('subjectCode') ?? ''}
            onChange={(e) => set('subjectCode', e.target.value)}
          >
            <option value="">{t('materials.allSubjects')}</option>
            {subjects.data?.map((s) => (
              <option key={s.code} value={s.code}>
                {s.nameUk}
              </option>
            ))}
          </select>
        </label>
        <label>
          {t('materials.grade')}
          <input
            type="number"
            min={1}
            max={12}
            value={params.get('grade') ?? ''}
            onChange={(e) => set('grade', e.target.value)}
          />
        </label>
      </div>
      <ErrorMessage error={error} />
      {data && data.length === 0 && <p>{t('materials.empty')}</p>}
      <ul className="lessons">
        {data?.map(({ lesson, childCount }) => (
          <li key={lesson.id}>
            <Link to={`/materials/${lesson.id}`}>
              {lesson.label} {lesson.title}
            </Link>{' '}
            <span className="muted">
              {t('common.pages', { first: lesson.firstPage, last: lesson.lastPage })} ·{' '}
              {t('materials.parts', { count: childCount })}
            </span>
          </li>
        ))}
      </ul>
    </div>
  );
}
