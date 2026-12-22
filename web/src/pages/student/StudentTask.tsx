import { Fragment } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useParams } from 'react-router';
import { call, studentClient, type StudentSchemas } from '../../api/client';
import { ErrorMessage } from '../../components/ErrorMessage';
import { useLoad } from '../../components/useLoad';

type Item = StudentSchemas['StudentTaskItem'];

/** A task as the student reads it; answering comes with attempts (S-08.4). The server never sends answer keys. */
export function StudentTask() {
  const { t } = useTranslation();
  const { id = '' } = useParams();
  const { data, error } = useLoad(
    () => call(studentClient.GET('/tasks/{id}', { params: { path: { id } } })),
    [id],
  );
  if (error) return <ErrorMessage error={error} />;
  if (!data) return <p>{t('common.loading')}</p>;
  const { card } = data;
  return (
    <div className="task">
      <p>
        <Link to={`/student/boards/${data.boardId}`}>{t('studentWork.backToBoard')}</Link>
      </p>
      <h2>{card.title}</h2>
      <p className="muted">
        {data.subjectName} · {t('studentWork.difficulty', { level: card.difficulty })} ·{' '}
        {t('studentWork.minutes', { count: card.estimatedMinutes })}
      </p>
      {data.description && <p>{data.description}</p>}
      <h3>{t('studentWork.instructions')}</h3>
      <p>{data.instructions}</p>
      {data.learningObjectives.length > 0 && (
        <>
          <h3>{t('studentWork.objectives')}</h3>
          <ul>
            {data.learningObjectives.map((o) => (
              <li key={o}>{o}</li>
            ))}
          </ul>
        </>
      )}
      <h3>{t('studentWork.questions')}</h3>
      <ol className="items">
        {data.items.map((item) => (
          <li key={item.id} className="item">
            <StudentItem item={item} />
          </li>
        ))}
      </ol>
      <p className="muted">{t('studentWork.answersSoon')}</p>
      {data.materials.length > 0 && (
        <>
          <h3>{t('studentWork.materials')}</h3>
          <ul>
            {data.materials.map((m) => (
              <li key={m.materialId}>
                {t(`materialKind.${m.kind}`, { defaultValue: m.kind })}: {m.label} {m.title}
              </li>
            ))}
          </ul>
        </>
      )}
    </div>
  );
}

function StudentItem({ item }: { item: Item }) {
  const { t } = useTranslation();
  const parts = item.itemType === 'FILL_BLANK' ? item.text.split('___') : [item.text];
  return (
    <>
      <p className="prompt">
        {parts.map((p, i) => (
          <Fragment key={i}>
            {p}
            {i < parts.length - 1 && <span className="blank" aria-label={t('studentWork.blank')} />}
          </Fragment>
        ))}
      </p>
      {item.itemType === 'MULTI_CHOICE' && <p className="muted">{t('studentWork.severalAnswers')}</p>}
      {item.options && item.options.length > 0 && (
        <ol type="a" className="options">
          {item.options.map((o, i) => (
            <li key={i}>{o}</li>
          ))}
        </ol>
      )}
      <p className="muted">
        {t(`itemType.${item.itemType}`, { defaultValue: item.itemType })} ·{' '}
        {t('studentWork.points', { count: Number(item.points) })}
      </p>
    </>
  );
}
