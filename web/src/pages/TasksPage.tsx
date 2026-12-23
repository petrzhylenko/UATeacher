import { useEffect, useMemo, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { call, client, type Schemas } from '../api/client';
import { ErrorMessage } from '../components/ErrorMessage';
import { useAction } from '../components/useAction';
import { useLoad } from '../components/useLoad';

type Enrollment = Schemas['StudentEnrollmentResponse'];
const POLL_MS = 2000;

/** E-08 first cut: the parent asks the teacher agent for a task on a reviewed lesson (D-103). */
export function TasksPage() {
  const { t } = useTranslation();
  const students = useLoad(() => call(client.GET('/students')), []);
  const [studentId, setStudentId] = useState<string>();
  const student = students.data?.find((s) => s.studentId === studentId) ?? students.data?.[0];

  if (students.error) return <ErrorMessage error={students.error} />;
  if (!students.data) return <p>{t('common.loading')}</p>;
  if (!student) return <p>{t('tasks.noStudent')}</p>;
  return (
    <div>
      <h2>{t('tasks.title')}</h2>
      {students.data.length > 1 && (
        <label>
          {t('tasks.student')}
          <select value={student.studentId} onChange={(e) => setStudentId(e.target.value)}>
            {students.data.map((s) => (
              <option key={s.studentId} value={s.studentId}>
                {s.firstName}
              </option>
            ))}
          </select>
        </label>
      )}
      <StudentTasks key={student.studentId} studentId={student.studentId} enrollments={student.enrollments} />
    </div>
  );
}

function StudentTasks({ studentId, enrollments }: { studentId: string; enrollments: Enrollment[] }) {
  const { t } = useTranslation();
  // a pending subject gets no work until it is started on «Програми» (ARCH-11 §3.3)
  const open = enrollments.filter((e) => e.status === 'ACTIVE');
  const waiting = enrollments.filter((e) => e.status === 'PENDING_CURRICULUM');
  const [enrollmentId, setEnrollmentId] = useState(open[0]?.enrollmentId ?? '');
  const enrollment = open.find((e) => e.enrollmentId === enrollmentId);
  const [lessonId, setLessonId] = useState('');
  const [difficulty, setDifficulty] = useState(3);
  const [mode, setMode] = useState<'TRAINER' | 'EXAMINER'>('TRAINER');

  const lessons = useLoad(
    () =>
      enrollment
        ? call(
            client.GET('/materials', {
              params: { query: { subjectCode: enrollment.subjectCode, grade: enrollment.grade } },
            }),
          )
        : Promise.resolve([]),
    [enrollment?.enrollmentId],
  );
  const path = { params: { path: { id: studentId } } };
  const requests = useLoad(() => call(client.GET('/students/{id}/task-generations', path)), [studentId]);
  const tasks = useLoad(() => call(client.GET('/students/{id}/tasks', path)), [studentId]);
  const reloadRequests = requests.reload;
  const reloadTasks = tasks.reload;

  // poll while the teacher agent works; the task list follows when a request finishes
  const pending = useMemo(
    () => (requests.data ?? []).filter((r) => r.status === 'QUEUED' || r.status === 'RUNNING').length,
    [requests.data],
  );
  const succeeded = (requests.data ?? []).filter((r) => r.status === 'SUCCEEDED').length;
  useEffect(() => {
    if (pending === 0) return;
    const timer = setInterval(() => void reloadRequests(), POLL_MS);
    return () => clearInterval(timer);
  }, [pending, reloadRequests]);
  useEffect(() => {
    void reloadTasks();
  }, [succeeded, reloadTasks]);

  const generate = useAction(reloadRequests);
  const submit = () =>
    void generate.run(() =>
      call(
        client.POST('/students/{id}/task-generations', {
          ...path,
          body: { enrollmentId, lessonMaterialId: lessonId, difficulty, mode },
        }),
      ),
    );

  return (
    <>
      {waiting.length > 0 && (
        <p className="muted">
          {t('tasks.notStarted', {
            subjects: waiting
              .map((e) => `${e.subjectName} (${t('common.grade', { grade: e.grade })})`)
              .join(', '),
          })}{' '}
          <Link to="/curricula">{t('tasks.startOnCurricula')}</Link>
        </p>
      )}
      <section className="card">
        <div className="toolbar">
          <label>
            {t('tasks.subject')}
            <select
              value={enrollmentId}
              onChange={(e) => {
                setEnrollmentId(e.target.value);
                setLessonId('');
              }}
            >
              {open.map((e) => (
                <option key={e.enrollmentId} value={e.enrollmentId}>
                  {e.subjectName} · {t('common.grade', { grade: e.grade })}
                </option>
              ))}
            </select>
          </label>
          <label>
            {t('tasks.lesson')}
            <select value={lessonId} onChange={(e) => setLessonId(e.target.value)}>
              <option value="">{t('tasks.chooseLesson')}</option>
              {lessons.data?.map(({ lesson }) => (
                <option key={lesson.id} value={lesson.id}>
                  {lesson.label} {lesson.title}
                </option>
              ))}
            </select>
          </label>
          <label>
            {t('tasks.difficulty')}
            <select value={difficulty} onChange={(e) => setDifficulty(Number(e.target.value))}>
              {[1, 2, 3, 4, 5].map((d) => (
                <option key={d} value={d}>
                  {d}
                </option>
              ))}
            </select>
          </label>
          <label>
            {t('tasks.mode')}
            <select value={mode} onChange={(e) => setMode(e.target.value as 'TRAINER' | 'EXAMINER')}>
              <option value="TRAINER">{t('tasks.modes.TRAINER')}</option>
              <option value="EXAMINER">{t('tasks.modes.EXAMINER')}</option>
            </select>
          </label>
          <button type="button" disabled={!lessonId || generate.busy} onClick={submit}>
            {t('tasks.generate')}
          </button>
        </div>
        {lessons.data && lessons.data.length === 0 && <p className="muted">{t('tasks.noLessons')}</p>}
        <ErrorMessage error={lessons.error ?? generate.error} />
      </section>

      {requests.data && requests.data.length > 0 && (
        <section>
          <h3>{t('tasks.requests')}</h3>
          <ul className="requests">
            {requests.data.map((r) => (
              <li key={r.id} className={`request ${r.status.toLowerCase()}`}>
                <span className="badge">{t(`tasks.generationStatus.${r.status}`)}</span> {r.lessonTitle}
                {r.variantOfTaskId && <span className="muted"> — {t('tasks.kind.variant')}</span>}
                {r.remedialForTaskId && <span className="muted"> — {t('tasks.kind.remedial')}</span>}
                {(r.status === 'QUEUED' || r.status === 'RUNNING') && (
                  <span className="muted"> — {t('tasks.generating')}</span>
                )}
                {r.status === 'FAILED' && r.errorCode && (
                  <span className="error-inline">
                    {' '}
                    — {t(`tasks.generationError.${r.errorCode}`, { defaultValue: r.errorCode })}
                  </span>
                )}
                {r.taskId && (
                  <>
                    {' '}
                    <Link to={`/tasks/${r.taskId}`}>{t('tasks.open')}</Link>
                  </>
                )}
              </li>
            ))}
          </ul>
        </section>
      )}

      <section>
        <h3>{t('tasks.list')}</h3>
        <ErrorMessage error={requests.error ?? tasks.error} />
        {tasks.data && tasks.data.length === 0 && <p className="muted">{t('tasks.empty')}</p>}
        <ul className="lessons">
          {tasks.data?.map((task) => (
            <li key={task.taskId}>
              <Link to={`/tasks/${task.taskId}`}>{task.title}</Link>{' '}
              <span className="badge">{t(`taskStatus.${task.status}`)}</span>{' '}
              {task.mode === 'EXAMINER' && <span className="badge">{t('tasks.modes.EXAMINER')}</span>}{' '}
              {task.origin === 'REMEDIAL' && <span className="badge">{t('tasks.kind.remedial')}</span>}{' '}
              {task.overdue && <span className="badge overdue">{t('tasks.overdue')}</span>}{' '}
              <span className="muted">
                {t('tasks.items', { count: task.itemCount })} ·{' '}
                {t('tasks.minutes', { count: task.estimatedMinutes })}
              </span>
            </li>
          ))}
        </ul>
      </section>
    </>
  );
}
