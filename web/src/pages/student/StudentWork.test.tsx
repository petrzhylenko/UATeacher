import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router';
import { studentClient, type StudentSchemas } from '../../api/client';
import { StudentAttempt } from './StudentAttempt';
import { StudentBoard } from './StudentBoards';
import { StudentTask } from './StudentTask';

const ok = (data: unknown) =>
  Promise.resolve({ data, response: new Response(null, { status: 200 }) }) as never;

const accepted = (data: unknown) =>
  Promise.resolve({ data, response: new Response(null, { status: 202 }) }) as never;

const items: StudentSchemas['StudentTaskItem'][] = [
  {
    id: 'i1',
    ordinal: 1,
    itemType: 'SINGLE_CHOICE',
    text: 'Спільнокореневе до «ліс»?',
    options: ['лис', 'лісник'],
    points: 2,
  },
  {
    id: 'i2',
    ordinal: 2,
    itemType: 'FILL_BLANK',
    text: 'Допиши: ___ овий.',
    options: [],
    blankCount: 1,
    points: 1,
  },
];

const summary = (status: StudentSchemas['AttemptStatus']): StudentSchemas['AttemptSummary'] => ({
  attemptId: 'a1',
  taskId: 't1',
  attemptNo: 1,
  status,
  startedAt: '2026-12-22T10:00:00Z',
});

const card = (
  taskId: string,
  status: StudentSchemas['TaskStatus'],
  title: string,
): StudentSchemas['TaskCardResponse'] => ({
  taskId,
  title,
  taskType: 'LESSON_EXERCISE',
  mode: 'TRAINER',
  status,
  difficulty: 2,
  estimatedMinutes: 10,
  itemCount: 4,
  overdue: false,
});

describe('student work', () => {
  afterEach(() => vi.restoreAllMocks());

  it('shows the board as columns of task cards', async () => {
    vi.spyOn(studentClient, 'GET').mockImplementation(() =>
      ok([card('t1', 'TO_DO', 'Корінь слова'), card('t2', 'DONE', 'Звуки')]),
    );
    render(
      <MemoryRouter initialEntries={['/student/boards/b1']}>
        <Routes>
          <Route path="/student/boards/:id" element={<StudentBoard />} />
        </Routes>
      </MemoryRouter>,
    );
    const todo = await screen.findByRole('region', { name: 'Зробити' });
    expect(within(todo).getByRole('link', { name: /Корінь слова/ })).toHaveAttribute(
      'href',
      '/student/tasks/t1',
    );
    expect(within(screen.getByRole('region', { name: 'Готово' })).getByText('Звуки')).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Спершу повторити' })).not.toBeInTheDocument();
  });

  it('shows the items of a task with blanks and options', async () => {
    const task: StudentSchemas['StudentTaskResponse'] = {
      card: card('t1', 'TO_DO', 'Корінь слова'),
      boardId: 'b1',
      subjectName: 'Українська мова',
      description: 'Потренуєшся знаходити корінь.',
      instructions: 'Виконай завдання по черзі.',
      learningObjectives: ['Знаходити корінь слова'],
      items,
      materials: [{ materialId: 'm1', kind: 'EXERCISE', title: 'Вправа 42', label: '42' }],
      allowedActions: ['START'],
    };
    vi.spyOn(studentClient, 'GET').mockImplementation(((path: string) =>
      ok(path === '/tasks/{id}' ? task : [])) as never);
    const post = vi
      .spyOn(studentClient, 'POST')
      .mockImplementation(() =>
        ok({ attempt: summary('DRAFT'), title: '', instructions: '', items, responses: [] }),
      );
    render(
      <MemoryRouter initialEntries={['/student/tasks/t1']}>
        <Routes>
          <Route path="/student/tasks/:id" element={<StudentTask />} />
          <Route path="/student/attempts/:id" element={<p>attempt page</p>} />
        </Routes>
      </MemoryRouter>,
    );
    expect(await screen.findByRole('heading', { name: 'Корінь слова' })).toBeInTheDocument();
    expect(screen.getByText('лісник')).toBeInTheDocument();
    expect(screen.getByLabelText('пропуск')).toBeInTheDocument();
    expect(screen.queryByText('___', { exact: false })).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: /До дошки/ })).toHaveAttribute('href', '/student/boards/b1');
    fireEvent.click(screen.getByRole('button', { name: 'Почати' }));
    expect(await screen.findByText('attempt page')).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/tasks/{id}/start', { params: { path: { id: 't1' } } });
  });

  it('autosaves answers and warns about unanswered items before submitting', async () => {
    const attempt: StudentSchemas['AttemptResponse'] = {
      attempt: summary('DRAFT'),
      title: 'Корінь слова',
      instructions: 'Виконай завдання по черзі.',
      items,
      responses: [],
      hints: [],
      hintsAllowed: false,
    };
    vi.spyOn(studentClient, 'GET').mockImplementation(() => ok(attempt));
    const put = vi
      .spyOn(studentClient, 'PUT')
      .mockImplementation(() => ok({ itemId: 'i1', answer: { selectedOptions: [1] } }));
    const post = vi.spyOn(studentClient, 'POST').mockImplementation(() => accepted(summary('SUBMITTED')));
    render(
      <MemoryRouter initialEntries={['/student/attempts/a1']}>
        <Routes>
          <Route path="/student/attempts/:id" element={<StudentAttempt />} />
          <Route path="/student/tasks/:id" element={<p>task page</p>} />
        </Routes>
      </MemoryRouter>,
    );
    fireEvent.click(await screen.findByRole('radio', { name: 'лісник' }));
    await waitFor(() => expect(screen.getByText('Збережено')).toBeInTheDocument(), { timeout: 3000 });
    expect(put).toHaveBeenCalledWith('/attempts/{id}/responses/{itemId}', {
      params: { path: { id: 'a1', itemId: 'i1' } },
      body: { selectedOptions: [1] },
    });

    fireEvent.click(screen.getByRole('button', { name: 'Здати' }));
    expect(screen.getByRole('alert')).toHaveTextContent('Без відповіді залишилось завдань: 1');
    expect(post).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole('button', { name: 'Все одно здати' }));
    expect(await screen.findByText('task page')).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/attempts/{id}/submit', { params: { path: { id: 'a1' } } });
  });

  it('asks for a hint on one item and shows it under the question', async () => {
    const attempt: StudentSchemas['AttemptResponse'] = {
      attempt: summary('DRAFT'),
      title: 'Корінь слова',
      instructions: 'Виконай завдання по черзі.',
      items,
      responses: [],
      hints: [],
      hintsAllowed: true,
    };
    vi.spyOn(studentClient, 'GET').mockImplementation(() => ok(attempt));
    const hint: StudentSchemas['HintView'] = {
      id: 'h1',
      itemId: items[0]!.id,
      level: 1,
      content: 'Подумай, яка частина слова спільна.',
      requestedAt: '2026-12-22T10:00:00Z',
    };
    const post = vi.spyOn(studentClient, 'POST').mockImplementation(() => accepted(hint));
    render(
      <MemoryRouter initialEntries={['/student/attempts/a1']}>
        <Routes>
          <Route path="/student/attempts/:id" element={<StudentAttempt />} />
        </Routes>
      </MemoryRouter>,
    );
    expect(await screen.findByText(/Без підказок твій результат вартий більше/)).toBeInTheDocument();
    fireEvent.click(screen.getAllByRole('button', { name: 'Підказка' })[0]!);
    expect(await screen.findByText('Подумай, яка частина слова спільна.')).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/attempts/{id}/hints', {
      params: { path: { id: 'a1' } },
      body: { itemId: items[0]!.id },
    });
    expect(screen.getByRole('button', { name: 'Ще підказка' })).toBeInTheDocument();
  });
});
