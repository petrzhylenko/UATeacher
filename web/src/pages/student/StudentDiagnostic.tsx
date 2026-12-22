import { useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { call, studentClient, type StudentSchemas } from '../../api/client';
import { ErrorMessage } from '../../components/ErrorMessage';
import { useLoad } from '../../components/useLoad';
import { AnswerInput } from './StudentAttempt';
import { ItemPrompt } from './StudentTask';

type Session = StudentSchemas['StudentDiagnosticSession'];
type Answer = StudentSchemas['ItemAnswer'];

const POLL_MS = 1500;
const RESUME_AFTER_MS = 60_000;

/** A banner on the student home while a diagnostic is open (S-07.6). */
export function DiagnosticBanner() {
  const { t } = useTranslation();
  const { data } = useLoad(() => call(studentClient.GET('/diagnostics/current')), []);
  if (!data?.session) return null;
  return (
    <p className="notice">
      {t('diagnostic.banner', { subject: data.session.subjectName })}{' '}
      <Link to="/student/diagnostic">{t('diagnostic.open')}</Link>
    </p>
  );
}

/**
 * The diagnostic (S-07.6): what the student thinks they know (only chooses where to start), then one question at a
 * time with no hints and no right/wrong feedback; the next question is written while the student waits.
 */
export function StudentDiagnostic() {
  const { t } = useTranslation();
  const current = useLoad(() => call(studentClient.GET('/diagnostics/current')), []);
  const [session, setSession] = useState<Session | null>();
  const [done, setDone] = useState(false);
  const [failure, setFailure] = useState<unknown>(null);
  const shown = session === undefined ? current.data?.session : session;

  useEffect(() => {
    if (!shown || shown.item || !shown.generating || shown.failed) return;
    const timer = window.setTimeout(async () => {
      try {
        const next = await call(studentClient.GET('/diagnostics/current'));
        setSession(next.session ?? null);
      } catch (e) {
        setFailure(e);
      }
    }, POLL_MS);
    return () => window.clearTimeout(timer);
  }, [shown]);

  if (current.error) return <ErrorMessage error={current.error} />;
  if (!current.data) return <p>{t('common.loading')}</p>;

  const act = async (step: () => Promise<Session>) => {
    setFailure(null);
    try {
      const next = await step();
      if (next.status === 'COMPLETED') setDone(true);
      setSession(next.status === 'IN_PROGRESS' ? next : null);
    } catch (e) {
      setFailure(e);
    }
  };

  if (done)
    return (
      <div>
        <h2>{t('diagnostic.title')}</h2>
        <p>{t('diagnostic.done')}</p>
        <Link to="/student">{t('diagnostic.back')}</Link>
      </div>
    );
  if (!shown)
    return (
      <div>
        <h2>{t('diagnostic.title')}</h2>
        <p className="muted">{t('diagnostic.none')}</p>
      </div>
    );
  const id = shown.sessionId;
  return (
    <div className="diagnostic">
      <h2>
        {t('diagnostic.title')} · {shown.subjectName}
      </h2>
      {shown.needsSelfReport ? (
        <SelfReport
          session={shown}
          onSubmit={(nodeIds) =>
            act(() =>
              call(
                studentClient.POST('/diagnostics/{id}/self-report', {
                  params: { path: { id } },
                  body: { nodeIds },
                }),
              ),
            )
          }
        />
      ) : shown.item ? (
        <Question
          key={shown.item.id}
          session={shown}
          onAnswer={(answer) =>
            act(() =>
              call(
                studentClient.POST('/diagnostics/{id}/items/{itemId}/answer', {
                  params: { path: { id, itemId: shown.item!.id } },
                  body: { answer },
                }),
              ),
            )
          }
        />
      ) : (
        <Waiting
          session={shown}
          onResume={() =>
            act(() => call(studentClient.POST('/diagnostics/{id}/resume', { params: { path: { id } } })))
          }
        />
      )}
      {failure !== null && <ErrorMessage error={failure} />}
    </div>
  );
}

function SelfReport({
  session,
  onSubmit,
}: {
  session: Session;
  onSubmit: (nodeIds: string[]) => Promise<void>;
}) {
  const { t } = useTranslation();
  const [chosen, setChosen] = useState<string[]>([]);
  const [busy, setBusy] = useState(false);
  return (
    <form
      onSubmit={(e) => {
        e.preventDefault();
        setBusy(true);
        void onSubmit(chosen).finally(() => setBusy(false));
      }}
    >
      <p>{t('diagnostic.intro', { count: session.itemBudget })}</p>
      {session.topics.length > 0 && (
        <fieldset>
          <legend>{t('diagnostic.selfReport')}</legend>
          {session.topics.map((topic) => (
            <label key={topic.nodeId}>
              <input
                type="checkbox"
                checked={chosen.includes(topic.nodeId)}
                onChange={() =>
                  setChosen((c) =>
                    c.includes(topic.nodeId) ? c.filter((x) => x !== topic.nodeId) : [...c, topic.nodeId],
                  )
                }
              />{' '}
              {topic.title}
            </label>
          ))}
        </fieldset>
      )}
      <button type="submit" disabled={busy}>
        {t('diagnostic.begin')}
      </button>
    </form>
  );
}

function Question({ session, onAnswer }: { session: Session; onAnswer: (a: Answer) => Promise<void> }) {
  const { t } = useTranslation();
  const item = session.item!;
  const [answer, setAnswer] = useState<Answer>();
  const [busy, setBusy] = useState(false);
  return (
    <form
      onSubmit={(e) => {
        e.preventDefault();
        if (!answer) return;
        setBusy(true);
        void onAnswer(answer).finally(() => setBusy(false));
      }}
    >
      <p className="muted">
        {t('diagnostic.progress', { n: session.itemsAnswered + 1, total: session.itemBudget })}
      </p>
      <ItemPrompt item={item} showOptions={false} />
      <AnswerInput item={item} answer={answer} disabled={busy} onChange={setAnswer} />
      <button type="submit" disabled={busy || !answer}>
        {t('diagnostic.next')}
      </button>
    </form>
  );
}

function Waiting({ session, onResume }: { session: Session; onResume: () => Promise<void> }) {
  const { t } = useTranslation();
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 5000);
    return () => window.clearInterval(timer);
  }, []);
  const since = session.generatingSince ? Date.parse(session.generatingSince) : now;
  const stuck = session.failed || !session.generating || now - since > RESUME_AFTER_MS;
  return (
    <div>
      <p>{session.failed ? t('diagnostic.failed') : t('diagnostic.preparing')}</p>
      {stuck && (
        <button type="button" onClick={() => void onResume()}>
          {t('diagnostic.retry')}
        </button>
      )}
    </div>
  );
}
