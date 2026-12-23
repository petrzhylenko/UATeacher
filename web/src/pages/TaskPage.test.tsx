import { render, screen, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router';
import { client, type Schemas } from '../api/client';
import { TaskPage } from './TaskPage';

const ok = (data: unknown) =>
  Promise.resolve({ data, response: new Response(null, { status: 200 }) }) as never;

const item = (id: string, variantNo: number, text: string): Schemas['ParentTaskItemResponse'] => ({
  id,
  ordinal: 1,
  itemType: 'FREE_TEXT',
  checkMode: 'AI',
  points: 1,
  text,
  variantNo,
});

const attempt = (
  attemptId: string,
  attemptNo: number,
  variantNo: number,
  itemId: string,
  value: string,
): Schemas['ParentAttemptResponse'] => ({
  attemptId,
  attemptNo,
  variantNo,
  status: 'SUBMITTED',
  startedAt: '2026-12-20T10:00:00Z',
  responses: [{ itemId, answer: { text: value } as Schemas['ItemAnswer'] }],
  hints: [],
});

const detail = {
  task: {
    taskId: 't1',
    boardId: 'b1',
    subjectCode: 'UKR_LANGUAGE',
    title: 'Контрольна',
    taskType: 'TEST',
    mode: 'EXAMINER',
    origin: 'PLANNER',
    status: 'IN_PROGRESS',
    difficulty: 2,
    estimatedMinutes: 15,
    itemCount: 1,
    createdAt: '2026-12-20T09:00:00Z',
    overdue: false,
  },
  description: null,
  instructions: 'Виконай завдання.',
  learningObjectives: [],
  competencies: [],
  items: [item('i1', 1, 'Перше питання'), item('i2', 2, 'Друге питання')],
  history: [],
  attempts: [attempt('a1', 1, 1, 'i1', 'відповідь один'), attempt('a2', 2, 2, 'i2', 'відповідь два')],
};

describe('TaskPage', () => {
  afterEach(() => vi.restoreAllMocks());

  it('lists under each attempt only the items of the variant it answered', async () => {
    vi.spyOn(client, 'GET').mockImplementation((() => ok(detail)) as never);
    render(
      <MemoryRouter initialEntries={['/tasks/t1']}>
        <Routes>
          <Route path="/tasks/:id" element={<TaskPage />} />
        </Routes>
      </MemoryRouter>,
    );

    const reviews = await screen.findAllByRole('heading', { level: 4 });
    expect(reviews).toHaveLength(2);
    for (const heading of reviews) {
      const section = heading.closest('section') as HTMLElement;
      expect(within(section).getAllByRole('listitem')).toHaveLength(1);
      expect(within(section).queryByText('без відповіді')).toBeNull();
    }
    expect(within(reviews[0]!.closest('section') as HTMLElement).getByText(/відповідь один/)).toBeTruthy();
    expect(within(reviews[1]!.closest('section') as HTMLElement).getByText(/відповідь два/)).toBeTruthy();
  });
});
