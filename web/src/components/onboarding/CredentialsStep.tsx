import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { call, client } from '../../api/client';
import { useAction } from '../useAction';
import { FieldError, ifMatch, StepForm, type StepProps } from './shared';

/** Step 2: the student's login. The password is sent once and stored only as a hash (ARCH-11 §3.2). */
export function CredentialsStep({ run, onSaved, onBack }: StepProps & { onBack: () => void }) {
  const { t } = useTranslation();
  const state = run.steps.credentials;
  const passwordSet = state.data?.passwordSet ?? false;
  const [username, setUsername] = useState(state.data?.username ?? '');
  const [password, setPassword] = useState('');
  const [repeat, setRepeat] = useState('');
  const { run: act, error, busy } = useAction();
  const mismatch = password !== repeat;
  const errors = [
    ...state.errors,
    ...(mismatch && repeat ? [{ field: 'passwordRepeat', code: 'PASSWORD_MISMATCH' }] : []),
  ];
  return (
    <StepForm
      title={t('onboarding.steps.credentials')}
      error={error}
      busy={busy}
      onBack={onBack}
      onSubmit={(advance) => {
        if (mismatch) return;
        void act(async () => {
          const saved = await call(
            client.PUT('/onboarding/steps/credentials', {
              params: ifMatch(run),
              body: { username, password: password || undefined },
            }),
          );
          setPassword('');
          setRepeat('');
          onSaved(saved, advance && saved.steps.credentials.status === 'VALID');
        });
      }}
    >
      <label>
        {t('onboarding.username')}
        <span className="row">
          <input
            value={username}
            maxLength={32}
            autoComplete="off"
            onChange={(e) => setUsername(e.target.value.toLowerCase())}
          />
          <button
            type="button"
            disabled={!run.steps.student.data?.firstName}
            onClick={() =>
              void act(async () => {
                const s = await call(
                  client.GET('/onboarding/suggestions/username', {
                    params: { query: { firstName: run.steps.student.data?.firstName ?? '' } },
                  }),
                );
                setUsername(s.username);
              })
            }
          >
            {t('onboarding.suggest')}
          </button>
        </span>
        <span className="muted">{t('onboarding.usernameHint')}</span>
        <FieldError errors={errors} field="username" />
      </label>
      {passwordSet && <p className="ok">{t('onboarding.passwordSet')}</p>}
      <div className="row">
        <label>
          {t('onboarding.password')}
          <input
            type="password"
            autoComplete="new-password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
          />
          <FieldError errors={errors} field="password" />
        </label>
        <label>
          {t('onboarding.passwordRepeat')}
          <input
            type="password"
            autoComplete="new-password"
            value={repeat}
            onChange={(e) => setRepeat(e.target.value)}
          />
          <FieldError errors={errors} field="passwordRepeat" />
        </label>
      </div>
      <span className="muted">{t('onboarding.passwordHint')}</span>
    </StepForm>
  );
}
