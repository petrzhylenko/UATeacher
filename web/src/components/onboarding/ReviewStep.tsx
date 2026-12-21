import { useTranslation } from 'react-i18next';
import { call, client, type Schemas } from '../../api/client';
import { ErrorMessage } from '../ErrorMessage';
import { useAction } from '../useAction';
import { ifMatch, STEP_KEYS, type Run, type StepKey } from './shared';

/** Summary of every step, the Finish button, and the jump back to a step that needs fixing. */
export function ReviewStep(props: {
  run: Run;
  onEdit: (step: StepKey) => void;
  onCompleted: (result: Schemas['OnboardingCompletedResponse']) => void;
  onFailed: () => void;
}) {
  const { t } = useTranslation();
  const { run } = props;
  const { student, credentials, subjects, availability, consents } = run.steps;
  const { run: act, error, busy } = useAction();
  const weekdays = t('onboarding.weekdays', { returnObjects: true }) as string[];
  const canFinish = run.allowedActions.includes('COMPLETE');
  return (
    <section className="card onboarding-step">
      <h3>{t('onboarding.steps.review')}</h3>
      <p className="muted">{t('onboarding.reviewIntro')}</p>
      <dl className="review">
        {STEP_KEYS.map((key) => (
          <div key={key}>
            <dt>
              {t(`onboarding.steps.${key}`)}{' '}
              <span className={`badge step-${run.steps[key].status}`}>
                {t(`onboarding.stepStatus.${run.steps[key].status}`)}
              </span>{' '}
              <button type="button" onClick={() => props.onEdit(key)}>
                {t('onboarding.edit')}
              </button>
            </dt>
            <dd>
              {key === 'student' && student.data && (
                <>
                  {student.data.firstName} {student.data.lastName}
                  {student.data.currentGrade && (
                    <>, {t('common.grade', { grade: student.data.currentGrade })}</>
                  )}
                </>
              )}
              {key === 'credentials' && credentials.data?.username}
              {key === 'subjects' && (
                <ul>
                  {(subjects.data?.subjects ?? []).map((s) => (
                    <li key={s.subjectCode}>
                      {s.subjectCode} —{' '}
                      {s.curriculumVersionId ? t('onboarding.willBeActive') : t('onboarding.willBePending')}
                    </li>
                  ))}
                </ul>
              )}
              {key === 'availability' && (
                <ul>
                  {(availability.data?.windows ?? []).map((w, i) => (
                    <li key={i}>
                      {weekdays[w.weekday ?? 0]} {w.startTime}–{w.endTime}{' '}
                      {t(`onboarding.kindValue.${w.kind ?? 'LEARNING_AVAILABLE'}`)}
                    </li>
                  ))}
                  {availability.data && (
                    <li>
                      {t('onboarding.dailyCap')}:{' '}
                      {t('onboarding.minutes', { count: availability.data.dailyLearningCapMinutes ?? 180 })}
                    </li>
                  )}
                </ul>
              )}
              {key === 'consents' && (
                <>
                  {t('onboarding.granted')}:{' '}
                  {(consents.data?.granted ?? []).map((g) => t(`consent.${g.type}.title`)).join(', ') ||
                    t('onboarding.noneGranted')}
                </>
              )}
            </dd>
          </div>
        ))}
      </dl>
      <ErrorMessage error={error} />
      {!canFinish && <p className="muted">{t('onboarding.finishHint')}</p>}
      <button
        type="button"
        className="primary"
        disabled={!canFinish || busy}
        onClick={() =>
          void act(async () => {
            props.onCompleted(await call(client.POST('/onboarding/complete', { params: ifMatch(run) })));
          }).then((ok) => {
            if (!ok) props.onFailed(); // reload: finish stores the fresh step statuses
          })
        }
      >
        {t('onboarding.finish')}
      </button>
    </section>
  );
}
