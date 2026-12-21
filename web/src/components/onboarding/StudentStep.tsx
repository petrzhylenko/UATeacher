import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { call, client } from '../../api/client';
import { useAction } from '../useAction';
import { FieldError, ifMatch, StepForm, type StepProps } from './shared';

const GRADES = Array.from({ length: 11 }, (_, i) => i + 2);

/** Step 1: the student's name, birth date and grade (ARCH-11 §3.1). */
export function StudentStep({ run, onSaved, onBack }: StepProps & { onBack?: () => void }) {
  const { t } = useTranslation();
  const state = run.steps.student;
  const [firstName, setFirstName] = useState(state.data?.firstName ?? '');
  const [lastName, setLastName] = useState(state.data?.lastName ?? '');
  const [birthDate, setBirthDate] = useState(state.data?.birthDate ?? '');
  const [grade, setGrade] = useState(state.data?.currentGrade?.toString() ?? '');
  const { run: act, error, busy } = useAction();
  return (
    <StepForm
      title={t('onboarding.steps.student')}
      error={error}
      busy={busy}
      onBack={onBack}
      onSubmit={(advance) =>
        void act(async () => {
          const saved = await call(
            client.PUT('/onboarding/steps/student', {
              params: ifMatch(run),
              body: {
                firstName,
                lastName: lastName || undefined,
                birthDate: birthDate || undefined,
                currentGrade: grade ? Number(grade) : undefined,
              },
            }),
          );
          onSaved(saved, advance && saved.steps.student.status === 'VALID');
        })
      }
    >
      <p className="muted">{t('onboarding.nameNote')}</p>
      <label>
        {t('onboarding.firstName')}
        <input value={firstName} maxLength={50} onChange={(e) => setFirstName(e.target.value)} />
        <FieldError errors={state.errors} field="firstName" />
      </label>
      <label>
        {t('onboarding.lastName')}
        <input value={lastName} maxLength={50} onChange={(e) => setLastName(e.target.value)} />
        <FieldError errors={state.errors} field="lastName" />
      </label>
      <div className="row">
        <label>
          {t('onboarding.birthDate')}
          <input type="date" value={birthDate} onChange={(e) => setBirthDate(e.target.value)} />
        </label>
        <label>
          {t('onboarding.currentGrade')}
          <select value={grade} onChange={(e) => setGrade(e.target.value)}>
            <option value="" />
            {GRADES.map((g) => (
              <option key={g} value={g}>
                {t('common.grade', { grade: g })}
              </option>
            ))}
          </select>
          <FieldError errors={state.errors} field="currentGrade" />
        </label>
      </div>
    </StepForm>
  );
}
