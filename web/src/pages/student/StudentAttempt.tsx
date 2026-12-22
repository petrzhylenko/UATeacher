import { useEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useNavigate, useParams } from 'react-router';
import { call, studentClient, type StudentSchemas } from '../../api/client';
import { ErrorMessage } from '../../components/ErrorMessage';
import { useLoad } from '../../components/useLoad';
import { EvaluationResult } from './EvaluationResult';
import { ItemPrompt } from './StudentTask';

type Item = StudentSchemas['StudentTaskItem'];
type Answer = StudentSchemas['ItemAnswer'];
type SaveState = 'saving' | 'saved' | 'error';
type Hint = StudentSchemas['HintView'];

const SAVE_DELAY_MS = 800;
const MAX_HINT_LEVEL = 3;
const MAX_HINTS_PER_ATTEMPT = 10;

/** True if the answer has nothing in it (the server then clears the response). */
export function isEmptyAnswer(a: Answer | undefined): boolean {
  if (!a) return true;
  return (
    !a.selectedOptions?.length &&
    !a.order?.length &&
    !(a.blanks ?? []).some((b) => b.trim() !== '') &&
    (a.number === undefined || a.number === null) &&
    !(a.text ?? '').trim()
  );
}

/**
 * An open attempt (S-08.4): every change autosaves after a short pause, and submitting first saves what is still
 * pending. A submitted attempt is shown read-only.
 */
export function StudentAttempt() {
  const { t } = useTranslation();
  const { id = '' } = useParams();
  const { data, error } = useLoad(
    () => call(studentClient.GET('/attempts/{id}', { params: { path: { id } } })),
    [id],
  );
  if (error) return <ErrorMessage error={error} />;
  if (!data) return <p>{t('common.loading')}</p>;
  return <AttemptForm key={data.attempt.attemptId} data={data} />;
}

function AttemptForm({ data }: { data: StudentSchemas['AttemptResponse'] }) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const id = data.attempt.attemptId;
  const [answers, setAnswers] = useState<Record<string, Answer>>(() =>
    Object.fromEntries(data.responses.map((r) => [r.itemId, r.answer])),
  );
  const [saveState, setSaveState] = useState<Record<string, SaveState>>({});
  const [submitError, setSubmitError] = useState<unknown>(null);
  const [confirming, setConfirming] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [hints, setHints] = useState<Hint[]>(data.hints);
  const [hintBusy, setHintBusy] = useState<string>();
  const [hintError, setHintError] = useState<{ itemId: string; error: unknown }>();
  const timers = useRef<Record<string, ReturnType<typeof setTimeout>>>({});
  const pending = useRef<Record<string, Answer>>({});

  useEffect(() => {
    const pendingTimers = timers.current;
    return () => Object.values(pendingTimers).forEach(clearTimeout);
  }, []);

  const draft = data.attempt.status === 'DRAFT';

  const save = async (itemId: string) => {
    const answer = pending.current[itemId];
    if (!answer) return;
    delete pending.current[itemId];
    setSaveState((s) => ({ ...s, [itemId]: 'saving' }));
    try {
      await call(
        studentClient.PUT('/attempts/{id}/responses/{itemId}', {
          params: { path: { id, itemId } },
          body: answer,
        }),
      );
      setSaveState((s) => ({ ...s, [itemId]: 'saved' }));
    } catch (e) {
      setSaveState((s) => ({ ...s, [itemId]: 'error' }));
      throw e;
    }
  };

  const change = (itemId: string, answer: Answer) => {
    setAnswers((a) => ({ ...a, [itemId]: answer }));
    setConfirming(false);
    pending.current[itemId] = answer;
    clearTimeout(timers.current[itemId]);
    timers.current[itemId] = setTimeout(() => void save(itemId).catch(() => undefined), SAVE_DELAY_MS);
  };

  const askHint = async (itemId: string) => {
    setHintBusy(itemId);
    setHintError(undefined);
    try {
      clearTimeout(timers.current[itemId]);
      await save(itemId); // the hint looks at the current answer
      const hint = await call(
        studentClient.POST('/attempts/{id}/hints', { params: { path: { id } }, body: { itemId } }),
      );
      setHints((h) => [...h, hint]);
    } catch (e) {
      setHintError({ itemId, error: e });
    } finally {
      setHintBusy(undefined);
    }
  };

  const canAskHint = (itemId: string) =>
    draft &&
    data.hintsAllowed &&
    hints.length < MAX_HINTS_PER_ATTEMPT &&
    hints.filter((h) => h.itemId === itemId).length < MAX_HINT_LEVEL;

  const unanswered = data.items.filter((i) => isEmptyAnswer(answers[i.id])).length;

  const submit = async () => {
    if (unanswered > 0 && !confirming) {
      setConfirming(true);
      return;
    }
    setSubmitting(true);
    setSubmitError(null);
    try {
      Object.values(timers.current).forEach(clearTimeout);
      await Promise.all(Object.keys(pending.current).map(save));
      await call(studentClient.POST('/attempts/{id}/submit', { params: { path: { id } } }));
      navigate(`/student/tasks/${data.attempt.taskId}`);
    } catch (e) {
      setSubmitError(e);
      setSubmitting(false);
    }
  };

  return (
    <div className="task attempt">
      <p>
        <Link to={`/student/tasks/${data.attempt.taskId}`}>{t('studentWork.backToTask')}</Link>
      </p>
      <h2>{data.title}</h2>
      <p className="muted">
        {t('studentWork.attemptNo', { n: data.attempt.attemptNo })} ·{' '}
        {t(`attemptStatus.${data.attempt.status}`, { defaultValue: data.attempt.status })}
      </p>
      <p>{data.instructions}</p>
      {draft && data.hintsAllowed && <p className="muted">{t('studentWork.hint.note')}</p>}
      {!draft && <EvaluationResult attemptId={id} items={data.items} />}
      <ol className="items">
        {data.items.map((item) => (
          <li key={item.id} className="item">
            <ItemPrompt item={item} showOptions={false} />
            <AnswerInput
              item={item}
              answer={answers[item.id]}
              disabled={!draft || submitting}
              onChange={(a) => change(item.id, a)}
            />
            {hints
              .filter((h) => h.itemId === item.id)
              .map((h) => (
                <p key={h.id} className="hint">
                  <strong>{t('studentWork.hint.label', { level: h.level })}</strong> {h.content}
                </p>
              ))}
            {canAskHint(item.id) && (
              <button
                type="button"
                className="secondary"
                onClick={() => void askHint(item.id)}
                disabled={hintBusy !== undefined || submitting}
              >
                {hintBusy === item.id
                  ? t('studentWork.hint.thinking')
                  : hints.some((h) => h.itemId === item.id)
                    ? t('studentWork.hint.more')
                    : t('studentWork.hint.ask')}
              </button>
            )}
            {hintError?.itemId === item.id && <ErrorMessage error={hintError.error} />}
            {saveState[item.id] && (
              <p className={`save-state ${saveState[item.id]}`} role="status">
                {t(`studentWork.save.${saveState[item.id]}`)}
              </p>
            )}
          </li>
        ))}
      </ol>
      {draft && (
        <div className="submit">
          {confirming && <p role="alert">{t('studentWork.unansweredWarning', { count: unanswered })}</p>}
          <button type="button" onClick={() => void submit()} disabled={submitting}>
            {confirming ? t('studentWork.submitAnyway') : t('studentWork.submit')}
          </button>
          {submitError !== null && <ErrorMessage error={submitError} />}
        </div>
      )}
    </div>
  );
}

export function AnswerInput({
  item,
  answer,
  disabled,
  onChange,
}: {
  item: Item;
  answer: Answer | undefined;
  disabled: boolean;
  onChange: (a: Answer) => void;
}) {
  const { t } = useTranslation();
  const options = item.options ?? [];
  const name = `item-${item.id}`;
  switch (item.itemType) {
    case 'SINGLE_CHOICE':
    case 'MULTI_CHOICE': {
      const multi = item.itemType === 'MULTI_CHOICE';
      const selected = answer?.selectedOptions ?? [];
      return (
        <fieldset className="choices" disabled={disabled}>
          <legend className="visually-hidden">{t('studentWork.yourAnswer')}</legend>
          {options.map((o, i) => (
            <label key={i}>
              <input
                type={multi ? 'checkbox' : 'radio'}
                name={name}
                checked={selected.includes(i)}
                onChange={() =>
                  onChange({
                    selectedOptions: multi
                      ? selected.includes(i)
                        ? selected.filter((s) => s !== i)
                        : [...selected, i].sort((a, b) => a - b)
                      : [i],
                  })
                }
              />{' '}
              {o}
            </label>
          ))}
        </fieldset>
      );
    }
    case 'ORDERING': {
      const order = answer?.order?.length === options.length ? answer.order : options.map((_, i) => i);
      const move = (pos: number, delta: number) => {
        const next = [...order];
        const other = pos + delta;
        next.splice(pos, 1, order[other] as number);
        next.splice(other, 1, order[pos] as number);
        onChange({ order: next });
      };
      return (
        <ol className="ordering">
          {order.map((optionIndex, pos) => (
            <li key={optionIndex}>
              <span>{options[optionIndex]}</span>{' '}
              <button
                type="button"
                disabled={disabled || pos === 0}
                aria-label={t('studentWork.moveUp', { text: options[optionIndex] })}
                onClick={() => move(pos, -1)}
              >
                ↑
              </button>
              <button
                type="button"
                disabled={disabled || pos === order.length - 1}
                aria-label={t('studentWork.moveDown', { text: options[optionIndex] })}
                onClick={() => move(pos, 1)}
              >
                ↓
              </button>
            </li>
          ))}
        </ol>
      );
    }
    case 'FILL_BLANK': {
      const count = item.blankCount ?? Math.max(1, item.text.split('___').length - 1);
      const blanks = answer?.blanks?.length === count ? answer.blanks : Array<string>(count).fill('');
      return (
        <div className="blanks">
          {blanks.map((b, i) => (
            <label key={i}>
              {t('studentWork.blankNo', { n: i + 1 })}{' '}
              <input
                type="text"
                value={b}
                disabled={disabled}
                maxLength={200}
                onChange={(e) => onChange({ blanks: blanks.map((x, j) => (j === i ? e.target.value : x)) })}
              />
            </label>
          ))}
        </div>
      );
    }
    case 'NUMERIC':
      return (
        <label>
          {t('studentWork.yourAnswer')}{' '}
          <input
            type="number"
            step="any"
            value={answer?.number ?? ''}
            disabled={disabled}
            onChange={(e) => onChange(e.target.value === '' ? {} : { number: Number(e.target.value) })}
          />
        </label>
      );
    case 'FREE_TEXT':
      return (
        <label className="free-text">
          {t('studentWork.yourAnswer')}
          <textarea
            rows={4}
            maxLength={2000}
            value={answer?.text ?? ''}
            disabled={disabled}
            onChange={(e) => onChange({ text: e.target.value })}
          />
        </label>
      );
    default:
      return null;
  }
}
