import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { client, type Schemas } from '../api/client';
import { PlanPage } from './PlanPage';

const ok = (data: unknown, status = 200) =>
  Promise.resolve({ data, response: new Response(null, { status }) }) as never;

const run: Schemas['PlanRunResponse'] = {
  planRunId: 'r1',
  studentId: 's1',
  trigger: 'NIGHTLY',
  status: 'COMPLETED',
  horizonFrom: '2026-12-22T06:00:00Z',
  horizonTo: '2026-12-29T22:00:00Z',
  startedAt: '2026-12-22T02:00:00Z',
  itemsCreated: 3,
  unscheduledTasks: 1,
  missedItems: 0,
  supplyRequested: 0,
  coverage: [
    {
      enrollmentId: 'e1',
      subjectId: 'sub1',
      subjectName: 'Українська мова',
      totalCompetencies: 10,
      proficient: 2,
      mastered: 1,
      gaps: 3,
      notAssessed: 5,
      yearProgress: 0.35,
      coverageProgress: 0.2,
      weeksLeft: 23,
      deviation: false,
    },
  ],
};

const schedule: Schemas['ScheduleResponse'] = {
  latestRun: run,
  items: [
    {
      itemId: 'i1',
      itemType: 'TASK_WORK',
      status: 'PLANNED',
      startsAt: '2026-12-22T14:00:00Z',
      endsAt: '2026-12-22T14:30:00Z',
      taskId: 't1',
      taskTitle: 'Будова слова',
      subjectName: 'Українська мова',
      lockedByParent: false,
    },
    {
      itemId: 'i2',
      itemType: 'BREAK',
      status: 'PLANNED',
      startsAt: '2026-12-22T14:30:00Z',
      endsAt: '2026-12-22T14:45:00Z',
      lockedByParent: false,
    },
    {
      itemId: 'i3',
      itemType: 'TASK_WORK',
      status: 'MISSED',
      startsAt: '2026-12-21T14:00:00Z',
      endsAt: '2026-12-21T14:20:00Z',
      taskId: 't2',
      taskTitle: 'Частини мови',
      lockedByParent: false,
    },
  ],
};

describe('PlanPage', () => {
  afterEach(() => vi.restoreAllMocks());

  it('shows the days, breaks, missed work and coverage, and replans on demand', async () => {
    vi.spyOn(client, 'GET').mockImplementation(((path: string) =>
      path === '/students' ? ok([{ studentId: 's1', firstName: 'Оля' }]) : ok(schedule)) as never);
    const post = vi.spyOn(client, 'POST').mockImplementation(() => ok(run));
    render(
      <MemoryRouter>
        <PlanPage />
      </MemoryRouter>,
    );
    expect(await screen.findByRole('link', { name: 'Будова слова' })).toHaveAttribute('href', '/tasks/t1');
    expect(screen.getByText('Перерва')).toBeInTheDocument();
    expect(screen.getByText('пропущено')).toBeInTheDocument();
    expect(screen.getByText(/для 1 завдання не знайшлося часу/)).toBeInTheDocument();
    expect(screen.getByText(/2 \/ 10 \(20%\)/)).toBeInTheDocument();
    expect(screen.getByText(/3 прогалини/)).toBeInTheDocument();
    expect(screen.getByText('35%')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Перепланувати' }));
    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/students/{id}/plan-runs', { params: { path: { id: 's1' } } }),
    );
  });

  it('says when nothing changed, with the tasks this call requested', async () => {
    vi.spyOn(client, 'GET').mockImplementation(((path: string) =>
      path === '/students' ? ok([{ studentId: 's1', firstName: 'Оля' }]) : ok(schedule)) as never);
    vi.spyOn(client, 'POST').mockImplementation(() =>
      ok({ ...run, itemsCreated: 0, supplyRequested: 1, unchanged: true }),
    );
    render(
      <MemoryRouter>
        <PlanPage />
      </MemoryRouter>,
    );
    fireEvent.click(await screen.findByRole('button', { name: 'Перепланувати' }));
    expect(
      await screen.findByText(
        'План не змінився: з минулого планування нічого нового · замовлено 1 нове завдання',
      ),
    ).toBeInTheDocument();
  });
});
