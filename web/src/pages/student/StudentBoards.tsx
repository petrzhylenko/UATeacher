import { useTranslation } from 'react-i18next';
import { Link, useParams } from 'react-router';
import { call, studentClient, type StudentSchemas } from '../../api/client';
import { ErrorMessage } from '../../components/ErrorMessage';
import { useLoad } from '../../components/useLoad';

type Status = StudentSchemas['TaskStatus'];
const COLUMNS: Status[] = ['TO_DO', 'IN_PROGRESS', 'REVIEW', 'REWORK', 'BLOCKED', 'DONE'];
const COUNT_KEY = {
  TO_DO: 'toDo',
  IN_PROGRESS: 'inProgress',
  REVIEW: 'review',
  REWORK: 'rework',
  DONE: 'done',
  BLOCKED: 'blocked',
} as const;

/** The student's subjects, one board each, with how much is waiting (ARCH-06 §5). */
export function StudentBoards({ emptyText }: { emptyText: string }) {
  const { t } = useTranslation();
  const { data, error } = useLoad(() => call(studentClient.GET('/boards')), []);
  if (error) return <ErrorMessage error={error} />;
  if (!data) return <p>{t('common.loading')}</p>;
  if (data.length === 0) return <p className="muted">{emptyText}</p>;
  return (
    <div>
      <h2>{t('studentWork.boards')}</h2>
      <ul className="boards">
        {data.map((b) => (
          <li key={b.boardId}>
            <Link to={`/student/boards/${b.boardId}`} className="board-link">
              <strong>{b.subjectName}</strong>
              <span className="muted">
                {COLUMNS.filter((c) => b.counts[COUNT_KEY[c as keyof typeof COUNT_KEY]] > 0)
                  .map(
                    (c) =>
                      `${t(`studentWork.columns.${c}`)}: ${b.counts[COUNT_KEY[c as keyof typeof COUNT_KEY]]}`,
                  )
                  .join(' · ')}
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </div>
  );
}

/** One subject board: task cards in columns by status (S-08.6). */
export function StudentBoard() {
  const { t } = useTranslation();
  const { id = '' } = useParams();
  const { data, error } = useLoad(
    () => call(studentClient.GET('/boards/{id}/tasks', { params: { path: { id } } })),
    [id],
  );
  if (error) return <ErrorMessage error={error} />;
  if (!data) return <p>{t('common.loading')}</p>;
  const columns = COLUMNS.filter((c) => c !== 'BLOCKED' || data.some((card) => card.status === c));
  return (
    <div>
      <p>
        <Link to="/student">{t('studentWork.backToBoards')}</Link>
      </p>
      <div className="kanban">
        {columns.map((column) => {
          const cards = data.filter((card) => card.status === column);
          return (
            <section key={column} className="column" aria-label={t(`studentWork.columns.${column}`)}>
              <h3>
                {t(`studentWork.columns.${column}`)} <span className="muted">{cards.length}</span>
              </h3>
              {cards.length === 0 && <p className="muted">{t('studentWork.noCards')}</p>}
              {cards.map((card) => (
                <Link key={card.taskId} to={`/student/tasks/${card.taskId}`} className="task-card">
                  <strong>{card.title}</strong>
                  <span className="muted">
                    {t('studentWork.items', { count: card.itemCount })} ·{' '}
                    {t('studentWork.minutes', { count: card.estimatedMinutes })}
                  </span>
                  {card.overdue && <span className="badge overdue">{t('studentWork.overdue')}</span>}
                </Link>
              ))}
            </section>
          );
        })}
      </div>
    </div>
  );
}
