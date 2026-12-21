import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { call, client } from '../api/client';
import { ConfirmButton } from '../components/ConfirmButton';
import { ErrorMessage } from '../components/ErrorMessage';
import { AvailabilityStep } from '../components/onboarding/AvailabilityStep';
import { ConsentsStep } from '../components/onboarding/ConsentsStep';
import { CredentialsStep } from '../components/onboarding/CredentialsStep';
import { ReviewStep } from '../components/onboarding/ReviewStep';
import { ifMatch, STEP_KEYS, type Run, type StepKey } from '../components/onboarding/shared';
import { StudentStep } from '../components/onboarding/StudentStep';
import { SubjectsStep } from '../components/onboarding/SubjectsStep';
import { useAction } from '../components/useAction';
import { useLoad } from '../components/useLoad';

type Position = StepKey | 'review';
const POSITIONS: Position[] = [...STEP_KEYS, 'review'];

/** The first step that is not done yet: where a resumed wizard opens. */
const resumeAt = (run: Run): Position => STEP_KEYS.find((k) => run.steps[k].status !== 'VALID') ?? 'review';

/**
 * Student onboarding wizard (S-02.5, ARCH-11): a server-side draft that can be left and resumed; the student is
 * created only by Finish.
 */
export function OnboardingPage({ onCompleted }: { onCompleted: () => void }) {
  const { t } = useTranslation();
  const loaded = useLoad(() => call(client.GET('/onboarding')), []);
  const [saved, setSaved] = useState<Run>();
  const [position, setPosition] = useState<Position>();
  const [done, setDone] = useState(false);
  const [notice, setNotice] = useState<string>();
  const discard = useAction();
  const run = saved && loaded.data && saved.version >= loaded.data.version ? saved : loaded.data;

  if (done)
    return (
      <section className="card">
        <p className="ok">{t('onboarding.completed')}</p>
        <Link to="/">{t('nav.documents')}</Link>
      </section>
    );
  if (!run) return <ErrorMessage error={loaded.error} />;

  const at = position ?? resumeAt(run);
  const index = POSITIONS.indexOf(at);
  const back = index > 0 ? () => setPosition(POSITIONS[index - 1]) : undefined;
  const onSaved = (next: Run, advance: boolean) => {
    setSaved(next);
    setNotice(t('onboarding.saved'));
    if (advance) setPosition(POSITIONS[index + 1]);
  };
  const go = (p: Position) => {
    setNotice(undefined);
    setPosition(p);
  };
  const stepProps = { run, onSaved, onBack: back ?? (() => undefined) };

  return (
    <div className="onboarding">
      <h2>{t('onboarding.title')}</h2>
      <p className="muted">{t('onboarding.intro')}</p>
      <ol className="stepper">
        {POSITIONS.map((p) => (
          <li key={p} className={p === at ? 'current' : undefined}>
            <button type="button" onClick={() => go(p)} aria-current={p === at ? 'step' : undefined}>
              {t(`onboarding.steps.${p}`)}
              {p !== 'review' && (
                <span className={`badge step-${run.steps[p].status}`}>
                  {t(`onboarding.stepStatus.${run.steps[p].status}`)}
                </span>
              )}
            </button>
          </li>
        ))}
      </ol>
      {notice && <p className="ok">{notice}</p>}
      {at === 'student' && <StudentStep key={at} run={run} onSaved={onSaved} />}
      {at === 'credentials' && <CredentialsStep key={at} {...stepProps} />}
      {at === 'subjects' && <SubjectsStep key={at} {...stepProps} />}
      {at === 'availability' && <AvailabilityStep key={at} {...stepProps} />}
      {at === 'consents' && <ConsentsStep key={at} {...stepProps} />}
      {at === 'review' && (
        <ReviewStep
          run={run}
          onEdit={go}
          onCompleted={() => {
            setDone(true);
            onCompleted();
          }}
          onFailed={() => void loaded.reload().then(() => setSaved(undefined))}
        />
      )}
      <div className="row discard">
        <ConfirmButton
          label={t('onboarding.discard')}
          question={t('onboarding.discardQuestion')}
          disabled={discard.busy}
          onConfirm={() =>
            void discard
              .run(() => call(client.DELETE('/onboarding', { params: ifMatch(run) })))
              .then(async (ok) => {
                if (!ok) return;
                setSaved(undefined);
                setPosition(undefined);
                setNotice(undefined);
                await loaded.reload(); // a fresh, empty draft
              })
          }
        />
        <ErrorMessage error={discard.error} />
      </div>
    </div>
  );
}
