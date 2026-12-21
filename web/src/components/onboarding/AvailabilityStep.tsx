import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { call, client, type Schemas } from '../../api/client';
import { useAction } from '../useAction';
import { FieldError, ifMatch, StepForm, type StepProps } from './shared';

type Window = Schemas['AvailabilityWindowData'];
const WEEKDAYS = [1, 2, 3, 4, 5, 6, 7];
const SCHOOL_DAYS = [1, 2, 3, 4, 5];

/** Step 4: the weekly schedule and daily caps (ARCH-11 §3.4). */
export function AvailabilityStep({ run, onSaved, onBack }: StepProps & { onBack: () => void }) {
  const { t } = useTranslation();
  const state = run.steps.availability;
  const subjects = run.steps.subjects.data?.subjects ?? [];
  const [windows, setWindows] = useState<Window[]>(state.data?.windows ?? []);
  const [cap, setCap] = useState(state.data?.dailyLearningCapMinutes ?? 180);
  const [subjectCaps, setSubjectCaps] = useState<Record<string, number>>(state.data?.subjectCaps ?? {});
  const { run: act, error, busy } = useAction();
  const weekdays = t('onboarding.weekdays', { returnObjects: true }) as string[];
  const set = (i: number, patch: Partial<Window>) =>
    setWindows((list) => list.map((w, j) => (j === i ? { ...w, ...patch } : w)));
  const template = (start: string, end: string, kind: Window['kind']) =>
    setWindows((list) => [
      ...list,
      ...SCHOOL_DAYS.map((weekday) => ({ weekday, startTime: start, endTime: end, kind })),
    ]);
  return (
    <StepForm
      title={t('onboarding.steps.availability')}
      error={error}
      busy={busy}
      onBack={onBack}
      onSubmit={(advance) =>
        void act(async () => {
          const saved = await call(
            client.PUT('/onboarding/steps/availability', {
              params: ifMatch(run),
              body: { windows, dailyLearningCapMinutes: cap, subjectCaps },
            }),
          );
          onSaved(saved, advance && saved.steps.availability.status === 'VALID');
        })
      }
    >
      <h4>{t('onboarding.windows')}</h4>
      <div className="row">
        <span className="muted">{t('onboarding.templates')}</span>
        <button type="button" onClick={() => template('08:30', '14:00', 'UNAVAILABLE')}>
          {t('onboarding.templateSchool')}
        </button>
        <button type="button" onClick={() => template('15:30', '18:00', 'LEARNING_AVAILABLE')}>
          {t('onboarding.templateLearning')}
        </button>
      </div>
      <FieldError errors={state.errors} field="windows" />
      <table className="windows">
        <thead>
          <tr>
            <th>{t('onboarding.weekday')}</th>
            <th>{t('onboarding.from')}</th>
            <th>{t('onboarding.to')}</th>
            <th>{t('onboarding.kind')}</th>
            <th />
          </tr>
        </thead>
        <tbody>
          {windows.map((w, i) => (
            <tr key={i}>
              <td>
                <select
                  aria-label={t('onboarding.weekday')}
                  value={w.weekday ?? ''}
                  onChange={(e) => set(i, { weekday: Number(e.target.value) })}
                >
                  {WEEKDAYS.map((d) => (
                    <option key={d} value={d}>
                      {weekdays[d]}
                    </option>
                  ))}
                </select>
                <FieldError errors={state.errors} field={`windows[${i}].weekday`} />
              </td>
              <td>
                <input
                  type="time"
                  aria-label={t('onboarding.from')}
                  value={w.startTime ?? ''}
                  onChange={(e) => set(i, { startTime: e.target.value })}
                />
                <FieldError errors={state.errors} field={`windows[${i}].startTime`} />
              </td>
              <td>
                <input
                  type="time"
                  aria-label={t('onboarding.to')}
                  value={w.endTime ?? ''}
                  onChange={(e) => set(i, { endTime: e.target.value })}
                />
                <FieldError errors={state.errors} field={`windows[${i}].endTime`} />
              </td>
              <td>
                <select
                  aria-label={t('onboarding.kind')}
                  value={w.kind ?? 'LEARNING_AVAILABLE'}
                  onChange={(e) => set(i, { kind: e.target.value as Window['kind'] })}
                >
                  <option value="LEARNING_AVAILABLE">{t('onboarding.kindValue.LEARNING_AVAILABLE')}</option>
                  <option value="UNAVAILABLE">{t('onboarding.kindValue.UNAVAILABLE')}</option>
                </select>
              </td>
              <td>
                <button type="button" onClick={() => setWindows((list) => list.filter((_, j) => j !== i))}>
                  {t('onboarding.removeWindow')}
                </button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <button
        type="button"
        onClick={() =>
          setWindows((list) => [
            ...list,
            { weekday: 1, startTime: '15:00', endTime: '16:00', kind: 'LEARNING_AVAILABLE' },
          ])
        }
      >
        {t('onboarding.addWindow')}
      </button>
      <label>
        {t('onboarding.dailyCap')}
        <input
          type="number"
          min={15}
          max={360}
          step={15}
          value={cap}
          onChange={(e) => setCap(Number(e.target.value))}
        />
        <FieldError errors={state.errors} field="dailyLearningCapMinutes" />
      </label>
      {subjects.map((s) => {
        const code = s.subjectCode ?? '';
        return (
          <label key={code}>
            {t('onboarding.subjectCap', { subject: code })}
            <input
              type="number"
              min={1}
              max={cap}
              value={subjectCaps[code] ?? ''}
              onChange={(e) =>
                setSubjectCaps((caps) => {
                  const next = { ...caps };
                  if (e.target.value) next[code] = Number(e.target.value);
                  else delete next[code];
                  return next;
                })
              }
            />
            <FieldError errors={state.errors} field={`subjectCaps.${code}`} />
          </label>
        );
      })}
    </StepForm>
  );
}
