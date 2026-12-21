import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { call, client, type Schemas } from '../../api/client';
import { ErrorMessage } from '../ErrorMessage';
import { useAction } from '../useAction';
import { useLoad } from '../useLoad';
import { FieldError, ifMatch, StepForm, type StepProps } from './shared';

type ConsentType = Schemas['ConsentType'];

/**
 * Step 5: optional consents (none is needed to finish) and the required acknowledgement of how data is processed
 * (ARCH-11 §3.5, P10).
 */
export function ConsentsStep({ run, onSaved, onBack }: StepProps & { onBack: () => void }) {
  const { t } = useTranslation();
  const state = run.steps.consents;
  const catalog = useLoad(() => call(client.GET('/onboarding/options/consents')), []);
  const [granted, setGranted] = useState<Set<ConsentType>>(
    new Set((state.data?.granted ?? []).flatMap((g) => (g.type ? [g.type] : []))),
  );
  const [acknowledged, setAcknowledged] = useState(state.data?.dataNoticeAcknowledged ?? false);
  const { run: act, error, busy } = useAction();
  const toggle = (type: ConsentType, on: boolean) =>
    setGranted((s) => {
      const next = new Set(s);
      if (on) next.add(type);
      else next.delete(type);
      return next;
    });
  return (
    <StepForm
      title={t('onboarding.steps.consents')}
      error={error}
      busy={busy || !catalog.data}
      onBack={onBack}
      onSubmit={(advance) =>
        void act(async () => {
          const c = catalog.data!;
          const saved = await call(
            client.PUT('/onboarding/steps/consents', {
              params: ifMatch(run),
              body: {
                granted: c.consents
                  .filter((i) => granted.has(i.type))
                  .map((i) => ({ type: i.type, textVersion: i.textVersion })),
                dataNoticeAcknowledged: acknowledged,
                dataNoticeVersion: c.dataNoticeVersion,
              },
            }),
          );
          onSaved(saved, advance && saved.steps.consents.status === 'VALID');
        })
      }
    >
      <ErrorMessage error={catalog.error} />
      <section className="card notice">
        <h4>{t('onboarding.dataNoticeTitle')}</h4>
        <p>{t('dataNotice.text')}</p>
        <label className="inline">
          <input type="checkbox" checked={acknowledged} onChange={(e) => setAcknowledged(e.target.checked)} />
          {t('onboarding.dataNoticeAck')}
        </label>
        <FieldError errors={state.errors} field="dataNoticeAcknowledged" />
        <FieldError errors={state.errors} field="dataNoticeVersion" />
      </section>
      <p className="muted">{t('onboarding.consentsIntro')}</p>
      {(catalog.data?.consents ?? []).map((c, i) => (
        <section key={c.type} className="consent">
          <label className="inline">
            <input
              type="checkbox"
              checked={granted.has(c.type)}
              onChange={(e) => toggle(c.type, e.target.checked)}
            />
            <strong>{t(`consent.${c.type}.title`)}</strong>
          </label>
          <p>{t(`consent.${c.type}.text`)}</p>
          <p className="muted">{t('onboarding.neededFrom', { milestone: c.neededFrom })}</p>
          <FieldError errors={state.errors} field={`granted[${i}].textVersion`} />
        </section>
      ))}
    </StepForm>
  );
}
