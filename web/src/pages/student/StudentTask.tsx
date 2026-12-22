import { Fragment, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useNavigate, useParams } from 'react-router';
import { call, studentClient, type StudentSchemas } from '../../api/client';
import { ErrorMessage } from '../../components/ErrorMessage';
import { useLoad } from '../../components/useLoad';

type Item = StudentSchemas['StudentTaskItem'];

/** A task as the student reads it, with start/continue and earlier attempts. The server never sends answer keys. */
export function StudentTask() {
  const { t } = useTranslation();
  const { id = '' } = useParams();
  const navigate = useNavigate();
  const [startError, setStartError] = useState<unknown>(null);
  const [starting, setStarting] = useState(false);
  const { data, error } = useLoad(
    () =>
      Promise.all([
        call(studentClient.GET('/tasks/{id}', { params: { path: { id } } })),
        call(studentClient.GET('/tasks/{id}/attempts', { params: { path: { id } } })),
      ]),
    [id],
  );
  if (error) return <ErrorMessage error={error} />;
  if (!data) return <p>{t('common.loading')}</p>;
  const [task, attempts] = data;
  const { card } = task;
  const start = async () => {
    setStarting(true);
    setStartError(null);
    try {
      const attempt = await call(studentClient.POST('/tasks/{id}/start', { params: { path: { id } } }));
      navigate(`/student/attempts/${attempt.attempt.attemptId}`);
    } catch (e) {
      setStartError(e);
      setStarting(false);
    }
  };
  return (
    <div className="task">
      <p>
        <Link to={`/student/boards/${task.boardId}`}>{t('studentWork.backToBoard')}</Link>
      </p>
      <h2>{card.title}</h2>
      <p className="muted">
        {task.subjectName} · {t('studentWork.difficulty', { level: card.difficulty })} ·{' '}
        {t('studentWork.minutes', { count: card.estimatedMinutes })}
        {card.overdue && (
          <>
            {' '}
            · <span className="badge overdue">{t('studentWork.overdue')}</span>
          </>
        )}
      </p>
      {task.description && <p>{task.description}</p>}
      <h3>{t('studentWork.instructions')}</h3>
      <p>{task.instructions}</p>
      {task.learningObjectives.length > 0 && (
        <>
          <h3>{t('studentWork.objectives')}</h3>
          <ul>
            {task.learningObjectives.map((o) => (
              <li key={o}>{o}</li>
            ))}
          </ul>
        </>
      )}
      <h3>{t('studentWork.questions')}</h3>
      <ol className="items">
        {task.items.map((item) => (
          <li key={item.id} className="item">
            <ItemPrompt item={item} />
          </li>
        ))}
      </ol>
      <div className="task-actions">
        <p className="muted">{t(`studentWork.statusHint.${card.status}`, { defaultValue: '' })}</p>
        {task.variantPending && <p className="muted">{t('studentWork.variantPending')}</p>}
        {task.allowedActions.includes('START') && (
          <button type="button" onClick={() => void start()} disabled={starting}>
            {card.status === 'REWORK' ? t('studentWork.tryAgain') : t('studentWork.start')}
          </button>
        )}
        {task.allowedActions.includes('CONTINUE') && task.currentAttemptId && (
          <Link className="button" to={`/student/attempts/${task.currentAttemptId}`}>
            {t('studentWork.continue')}
          </Link>
        )}
        {startError !== null && <ErrorMessage error={startError} />}
      </div>
      {attempts.length > 0 && (
        <>
          <h3>{t('studentWork.attempts')}</h3>
          <ul>
            {attempts.map((a) => (
              <li key={a.attemptId}>
                <Link to={`/student/attempts/${a.attemptId}`}>
                  {t('studentWork.attemptNo', { n: a.attemptNo })}
                </Link>{' '}
                · {t(`attemptStatus.${a.status}`, { defaultValue: a.status })}
              </li>
            ))}
          </ul>
        </>
      )}
      {task.materials.length > 0 && (
        <>
          <h3>{t('studentWork.materials')}</h3>
          <ul>
            {task.materials.map((m) => (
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

/** The question of an item: its text (blanks marked), options and points. */
export function ItemPrompt({ item, showOptions = true }: { item: Item; showOptions?: boolean }) {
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
      {showOptions && item.options && item.options.length > 0 && (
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
