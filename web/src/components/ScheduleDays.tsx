import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';

/** The fields both apps' schedule items share (the parent and student APIs have their own generated copies). */
export interface ScheduleEntry {
  itemId: string;
  itemType: string;
  status: string;
  startsAt: string;
  endsAt: string;
  taskId?: string | null;
  taskTitle?: string | null;
  subjectName?: string | null;
  rescheduledFromId?: string | null;
}

const KYIV = 'Europe/Kyiv';
const day = (iso: string) =>
  new Date(iso).toLocaleDateString('uk-UA', {
    timeZone: KYIV,
    weekday: 'long',
    day: 'numeric',
    month: 'long',
  });
const time = (iso: string) =>
  new Date(iso).toLocaleTimeString('uk-UA', { timeZone: KYIV, hour: '2-digit', minute: '2-digit' });

/** Schedule items grouped by day (Europe/Kyiv), with breaks and the status of past items. */
export function ScheduleDays({
  items,
  taskLink,
}: {
  items: ScheduleEntry[];
  taskLink: (taskId: string) => string;
}) {
  const { t } = useTranslation();
  if (items.length === 0) return <p className="muted">{t('plan.empty')}</p>;
  const days = new Map<string, ScheduleEntry[]>();
  for (const i of items) days.set(day(i.startsAt), [...(days.get(day(i.startsAt)) ?? []), i]);
  return (
    <div className="schedule">
      {[...days.entries()].map(([d, list]) => (
        <section key={d}>
          <h4>{d}</h4>
          <ul>
            {list.map((i) => (
              <li key={i.itemId} className={`item-${i.itemType} status-${i.status}`}>
                <span className="time">
                  {time(i.startsAt)}–{time(i.endsAt)}
                </span>{' '}
                {i.itemType === 'BREAK' ? (
                  <em>{t('plan.break')}</em>
                ) : (
                  <>
                    {i.subjectName && <span className="muted">{i.subjectName} · </span>}
                    {i.taskId ? <Link to={taskLink(i.taskId)}>{i.taskTitle ?? i.taskId}</Link> : i.taskTitle}
                  </>
                )}
                {i.status !== 'PLANNED' && <span className="badge">{t(`scheduleStatus.${i.status}`)}</span>}
                {i.rescheduledFromId && <span className="muted"> · {t('plan.rescheduled')}</span>}
              </li>
            ))}
          </ul>
        </section>
      ))}
    </div>
  );
}
