import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { call, client, type Schemas } from '../../api/client';
import { ErrorMessage } from '../ErrorMessage';
import { useAction } from '../useAction';
import { useLoad } from '../useLoad';
import { FieldError, ifMatch, StepForm, type StepProps } from './shared';

type Choice = Schemas['SubjectChoice'];

/**
 * Step 3: which subjects the student learns, and with which active curriculum and textbook. A subject without a
 * curriculum becomes a pending enrollment that starts once a curriculum is activated (D-72).
 */
export function SubjectsStep({ run, onSaved, onBack }: StepProps & { onBack: () => void }) {
  const { t } = useTranslation();
  const state = run.steps.subjects;
  const grade = run.steps.student.data?.currentGrade ?? 0;
  const options = useLoad(
    () =>
      grade
        ? call(client.GET('/onboarding/options/subjects', { params: { query: { grade } } }))
        : Promise.resolve([]),
    [grade],
  );
  const [chosen, setChosen] = useState<Choice[]>(state.data?.subjects ?? []);
  const { run: act, error, busy } = useAction();
  const indexOf = (code: string) => chosen.findIndex((c) => c.subjectCode === code);
  const update = (code: string, patch: Partial<Choice>) =>
    setChosen((list) => list.map((c) => (c.subjectCode === code ? { ...c, ...patch } : c)));
  const toggle = (option: Schemas['SubjectOptionResponse'], on: boolean) =>
    setChosen((list) =>
      on
        ? [
            ...list,
            {
              subjectCode: option.subjectCode,
              curriculumVersionId: option.curricula[0]?.curriculumVersionId,
            },
          ]
        : list.filter((c) => c.subjectCode !== option.subjectCode),
    );
  return (
    <StepForm
      title={t('onboarding.steps.subjects')}
      error={error}
      busy={busy}
      onBack={onBack}
      onSubmit={(advance) =>
        void act(async () => {
          const saved = await call(
            client.PUT('/onboarding/steps/subjects', { params: ifMatch(run), body: { subjects: chosen } }),
          );
          onSaved(saved, advance && saved.steps.subjects.status === 'VALID');
        })
      }
    >
      <p className="muted">{t('onboarding.subjectsIntro')}</p>
      <ErrorMessage error={options.error} />
      <FieldError errors={state.errors} field="subjects" />
      <ul className="subject-options">
        {(options.data ?? []).map((o) => {
          const i = indexOf(o.subjectCode);
          const choice = chosen[i];
          const at = `subjects[${i}].`;
          return (
            <li key={o.subjectCode}>
              <label className="inline">
                <input type="checkbox" checked={i >= 0} onChange={(e) => toggle(o, e.target.checked)} />
                {o.nameUk}
              </label>
              {choice && (
                <div className="row">
                  <label>
                    {t('onboarding.subjectGrade')}
                    <select
                      value={choice.grade ?? grade}
                      onChange={(e) => update(o.subjectCode, { grade: Number(e.target.value) })}
                    >
                      {[grade - 1, grade, grade + 1]
                        .filter((g) => g >= 1 && g <= 12)
                        .map((g) => (
                          <option key={g} value={g}>
                            {t('common.grade', { grade: g })}
                          </option>
                        ))}
                    </select>
                    <FieldError errors={state.errors} field={at + 'grade'} />
                  </label>
                  <label>
                    {t('onboarding.curriculum')}
                    <select
                      value={choice.curriculumVersionId ?? ''}
                      onChange={(e) =>
                        update(o.subjectCode, { curriculumVersionId: e.target.value || undefined })
                      }
                    >
                      <option value="">{t('onboarding.noCurriculum')}</option>
                      {o.curricula.map((c) => (
                        <option key={c.curriculumVersionId} value={c.curriculumVersionId}>
                          {c.curriculumName} — {c.editionLabel}
                        </option>
                      ))}
                    </select>
                    <FieldError errors={state.errors} field={at + 'curriculumVersionId'} />
                  </label>
                  <label>
                    {t('onboarding.textbook')}
                    <select
                      value={choice.textbookDocumentId ?? ''}
                      onChange={(e) =>
                        update(o.subjectCode, { textbookDocumentId: e.target.value || undefined })
                      }
                    >
                      <option value="">{t('onboarding.noTextbook')}</option>
                      {o.textbooks.map((d) => (
                        <option key={d.documentId} value={d.documentId}>
                          {d.title}
                        </option>
                      ))}
                    </select>
                    <FieldError errors={state.errors} field={at + 'textbookDocumentId'} />
                  </label>
                  {!choice.curriculumVersionId && <p className="muted">{t('onboarding.pendingNote')}</p>}
                  <FieldError errors={state.errors} field={at + 'subjectCode'} />
                </div>
              )}
            </li>
          );
        })}
      </ul>
    </StepForm>
  );
}
