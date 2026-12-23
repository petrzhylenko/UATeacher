import { useTranslation } from 'react-i18next';
import { Link, useParams } from 'react-router';
import { call, client, type Schemas } from '../api/client';
import { ErrorMessage } from '../components/ErrorMessage';
import { useLoad } from '../components/useLoad';
import { ParentEvaluation } from './ParentEvaluation';
import { TaskGating } from './TaskGating';

type Item = Schemas['ParentTaskItemResponse'];

/** A task as the parent reviews it: items with answer keys and the status history (OQ-31). */
export function TaskPage() {
  const { t } = useTranslation();
  const { id = '' } = useParams();
  const { data, error, reload } = useLoad(
    () => call(client.GET('/tasks/{id}', { params: { path: { id } } })),
    [id],
  );
  if (error) return <ErrorMessage error={error} />;
  if (!data) return <p>{t('common.loading')}</p>;
  const { task } = data;
  return (
    <div className="task">
      <p>
        <Link to="/tasks">← {t('tasks.title')}</Link>
      </p>
      <h2>
        {task.title} <span className="badge">{t(`taskStatus.${task.status}`)}</span>
      </h2>
      <p className="muted">
        {t('tasks.difficulty')}: {task.difficulty} · {t('tasks.minutes', { count: task.estimatedMinutes })}
        {data.promptVersion && <> · {data.promptVersion}</>}
      </p>
      {task.status === 'BLOCKED' && <TaskGating taskId={task.taskId} onUnblocked={() => void reload()} />}
      {data.description && <p>{data.description}</p>}
      <h3>{t('tasks.instructions')}</h3>
      <p>{data.instructions}</p>
      {data.learningObjectives.length > 0 && (
        <>
          <h3>{t('tasks.objectives')}</h3>
          <ul>
            {data.learningObjectives.map((o) => (
              <li key={o}>{o}</li>
            ))}
          </ul>
        </>
      )}
      {data.competencies.length > 0 && (
        <>
          <h3>{t('tasks.competencies')}</h3>
          <ul>
            {data.competencies.map((c) => (
              <li key={c.id}>
                <code>{c.code}</code> {c.statement}
              </li>
            ))}
          </ul>
        </>
      )}
      <ol className="items">
        {data.items.map((item) => (
          <li key={item.id} className="item">
            <ItemView item={item} />
          </li>
        ))}
      </ol>
      {data.attempts.length > 0 && (
        <>
          <h3>{t('tasks.attempts')}</h3>
          {data.attempts.map((a) => {
            const attemptItems = data.items.filter((i) => i.variantNo === a.variantNo);
            return (
              <section key={a.attemptId} className="attempt-review">
                <h4>
                  {t('tasks.attemptNo', { n: a.attemptNo })} ·{' '}
                  {t(`attemptStatus.${a.status}`, { defaultValue: a.status })}
                  {a.submittedAt && <> · {new Date(a.submittedAt).toLocaleString('uk-UA')}</>}
                </h4>
                <ol>
                  {attemptItems.map((item) => {
                    const r = a.responses.find((x) => x.itemId === item.id);
                    return (
                      <li key={item.id}>
                        {r ? formatAnswer(item, r.answer) : <em>{t('tasks.noAnswer')}</em>}
                        {a.hints
                          .filter((h) => h.itemId === item.id)
                          .map((h) => (
                            <p key={h.requestedAt} className="hint">
                              <strong>{t('studentWork.hint.label', { level: h.level })}</strong> {h.content}
                            </p>
                          ))}
                      </li>
                    );
                  })}
                </ol>
                <ParentEvaluation
                  attemptId={a.attemptId}
                  evaluation={a.evaluation}
                  items={attemptItems}
                  onRetried={() => void reload()}
                />
              </section>
            );
          })}
        </>
      )}
      <h3>{t('tasks.history')}</h3>
      <ul className="history">
        {data.history.map((h) => (
          <li key={h.occurredAt + h.toStatus}>
            {new Date(h.occurredAt).toLocaleString('uk-UA')} — {t(`taskStatus.${h.toStatus}`)} (
            {t(`transitionReason.${h.reason}`, { defaultValue: h.reason })})
          </li>
        ))}
      </ul>
    </div>
  );
}

function ItemView({ item }: { item: Item }) {
  const { t } = useTranslation();
  const key = item.answerKey;
  return (
    <>
      <p className="muted">
        {item.variantNo > 1 && <>{t('tasks.variant', { n: item.variantNo })} · </>}
        {t(`itemType.${item.itemType}`)} · {t('studentWork.points', { count: Number(item.points) })} ·{' '}
        {t(`tasks.checkedBy.${item.checkMode}`)}
        {item.sourceLabel && <> · {t('tasks.source', { label: item.sourceLabel })}</>}
      </p>
      <p className="prompt">{item.text}</p>
      {item.options && item.options.length > 0 && (
        <ol type="a" className="options">
          {item.options.map((o, i) => (
            <li key={i} className={key?.correctOptions?.includes(i) ? 'correct' : undefined}>
              {o}
            </li>
          ))}
        </ol>
      )}
      {key && (
        <p className="answer">
          <strong>{t('tasks.answer')}:</strong> <AnswerText item={item} />
        </p>
      )}
    </>
  );
}

function AnswerText({ item }: { item: Item }) {
  const { t } = useTranslation();
  const key = item.answerKey!;
  const options = item.options ?? [];
  if (key.order && key.order.length > 0) return <>{key.order.map((i) => options[i]).join(' → ')}</>;
  if (key.correctOptions && key.correctOptions.length > 0)
    return <>{key.correctOptions.map((i) => options[i]).join('; ')}</>;
  if (key.blankAnswers && key.blankAnswers.length > 0)
    return <>{key.blankAnswers.map((accepted) => accepted.join(' / ')).join(' · ')}</>;
  if (key.numericAnswer !== undefined)
    return (
      <>
        {key.numericAnswer}
        {key.tolerance ? <> ({t('tasks.tolerance', { value: key.tolerance })})</> : null}
      </>
    );
  if (key.referenceAnswer)
    return (
      <>
        <em>{t('tasks.reference')}:</em> {key.referenceAnswer}
      </>
    );
  return null;
}

/** The student's answer as text: chosen options by text, the order, the blanks, the number or the text. */
export function formatAnswer(item: Item, a: Schemas['ItemAnswer']): string {
  const options = item.options ?? [];
  if (a.selectedOptions?.length) return a.selectedOptions.map((i) => options[i] ?? `#${i}`).join('; ');
  if (a.order?.length) return a.order.map((i) => options[i] ?? `#${i}`).join(' → ');
  if (a.blanks?.length) return a.blanks.join(' | ');
  if (a.number !== undefined && a.number !== null) return String(a.number);
  return a.text ?? '';
}
