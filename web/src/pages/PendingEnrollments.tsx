import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { call, client, type Schemas } from '../api/client';
import { ErrorMessage } from '../components/ErrorMessage';
import { useAction } from '../components/useAction';
import { useLoad } from '../components/useLoad';

type Enrollment = Schemas['StudentEnrollmentResponse'];

/**
 * Subjects enrolled before their curriculum existed (D-72). Once an active version covers one, the parent starts it
 * here with that version and optionally a textbook (ARCH-11 §3.3); the diagnostic then starts by itself.
 */
export function PendingEnrollments() {
  const { t } = useTranslation();
  const { data, error, reload } = useLoad(() => call(client.GET('/students')), []);
  const pending = (data ?? []).flatMap((s) =>
    s.enrollments
      .filter((e) => e.status === 'PENDING_CURRICULUM')
      .map((e) => ({ student: s.firstName, enrollment: e })),
  );
  if (error) return <ErrorMessage error={error} />;
  if (pending.length === 0) return null;
  return (
    <section className="card" aria-labelledby="pending-title">
      <h3 id="pending-title">{t('enrollments.pendingTitle')}</h3>
      <ul>
        {pending.map(({ student, enrollment }) => (
          <li key={enrollment.enrollmentId}>
            <PendingEnrollment student={student} enrollment={enrollment} onStarted={reload} />
          </li>
        ))}
      </ul>
    </section>
  );
}

function PendingEnrollment({
  student,
  enrollment,
  onStarted,
}: {
  student: string;
  enrollment: Enrollment;
  onStarted: () => unknown;
}) {
  const { t } = useTranslation();
  const curricula = enrollment.curriculumOptions;
  const [version, setVersion] = useState(curricula[0]?.curriculumVersionId ?? '');
  const [textbook, setTextbook] = useState('');
  const { run, error, busy } = useAction(onStarted);
  const label = t('enrollments.subject', {
    student,
    subject: enrollment.subjectName,
    grade: enrollment.grade,
  });
  if (curricula.length === 0)
    return (
      <p>
        {label} — <span className="muted">{t('enrollments.waiting')}</span>
      </p>
    );
  return (
    <form
      onSubmit={(e) => {
        e.preventDefault();
        void run(() =>
          call(
            client.POST('/enrollments/{id}/start', {
              params: { path: { id: enrollment.enrollmentId } },
              body: { curriculumVersionId: version, textbookDocumentId: textbook || undefined },
            }),
          ),
        );
      }}
    >
      <p>
        {label} — <span className="badge">{t('enrollments.canStart')}</span>
      </p>
      <label>
        {t('enrollments.curriculum')}{' '}
        <select value={version} onChange={(e) => setVersion(e.target.value)}>
          {curricula.map((c) => (
            <option key={c.curriculumVersionId} value={c.curriculumVersionId}>
              {c.curriculumName} ({c.editionLabel})
            </option>
          ))}
        </select>
      </label>{' '}
      <label>
        {t('enrollments.textbook')}{' '}
        <select value={textbook} onChange={(e) => setTextbook(e.target.value)}>
          <option value="">{t('enrollments.noTextbook')}</option>
          {enrollment.textbookOptions.map((b) => (
            <option key={b.documentId} value={b.documentId}>
              {b.title}
            </option>
          ))}
        </select>
      </label>{' '}
      <button type="submit" disabled={busy || !version}>
        {t('enrollments.start')}
      </button>
      <ErrorMessage error={error} />
    </form>
  );
}
