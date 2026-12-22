import { render, screen, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router';
import { studentClient, type StudentSchemas } from '../../api/client';
import { StudentBoard } from './StudentBoards';
import { StudentTask } from './StudentTask';

const ok = (data: unknown) =>
  Promise.resolve({ data, response: new Response(null, { status: 200 }) }) as never;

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
      items: [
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
      ],
      materials: [{ materialId: 'm1', kind: 'EXERCISE', title: 'Вправа 42', label: '42' }],
      allowedActions: [],
    };
    vi.spyOn(studentClient, 'GET').mockImplementation(() => ok(task));
    render(
      <MemoryRouter initialEntries={['/student/tasks/t1']}>
        <Routes>
          <Route path="/student/tasks/:id" element={<StudentTask />} />
        </Routes>
      </MemoryRouter>,
    );
    expect(await screen.findByRole('heading', { name: 'Корінь слова' })).toBeInTheDocument();
    expect(screen.getByText('лісник')).toBeInTheDocument();
    expect(screen.getByLabelText('пропуск')).toBeInTheDocument();
    expect(screen.queryByText('___', { exact: false })).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: /До дошки/ })).toHaveAttribute('href', '/student/boards/b1');
  });
});
