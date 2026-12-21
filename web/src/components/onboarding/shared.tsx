import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import type { Schemas } from '../../api/client';
import { ErrorMessage } from '../ErrorMessage';

export type Run = Schemas['OnboardingRunResponse'];
export type StepKey = keyof Run['steps'];
export type Violation = Schemas['FieldViolation'];

export const STEP_KEYS: StepKey[] = ['student', 'credentials', 'subjects', 'availability', 'consents'];

/** The run version the server expects back (ARCH-11 §8.1). */
export const ifMatch = (run: Run) => ({ header: { 'If-Match': `"${run.version}"` } });

/** Props of every step form: the run as read, and what to do after a save. */
export interface StepProps {
  run: Run;
  onSaved: (run: Run, advance: boolean) => void;
}

/** The translated messages of the errors for exactly this field. */
export function FieldError({ errors, field }: { errors: Violation[]; field: string }) {
  const { t } = useTranslation();
  const mine = errors.filter((e) => e.field === field);
  if (mine.length === 0) return null;
  return (
    <span className="field-error" role="alert">
      {mine
        .map((e) => t(`fieldError.${e.code}`, { defaultValue: e.code, ...(e.params as object) }))
        .join(' ')}
    </span>
  );
}

/** Frame of a step: its form, the request error, and Back / Save / Save-and-next. */
export function StepForm(props: {
  title: string;
  error: unknown;
  busy: boolean;
  onSubmit: (advance: boolean) => void;
  onBack?: () => void;
  children: ReactNode;
}) {
  const { t } = useTranslation();
  return (
    <form
      className="card edit-form onboarding-step"
      onSubmit={(e) => {
        e.preventDefault();
        props.onSubmit(true);
      }}
    >
      <h3>{props.title}</h3>
      {props.children}
      <ErrorMessage error={props.error} />
      <div className="row">
        {props.onBack && (
          <button type="button" onClick={props.onBack}>
            {t('onboarding.back')}
          </button>
        )}
        <button type="button" disabled={props.busy} onClick={() => props.onSubmit(false)}>
          {t('onboarding.save')}
        </button>
        <button type="submit" disabled={props.busy}>
          {t('onboarding.next')}
        </button>
      </div>
    </form>
  );
}
