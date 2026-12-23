import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { client, type Schemas } from '../api/client';
import { TasksPage } from './TasksPage';

const ok = (data: unknown) =>
  Promise.resolve({ data, response: new Response(null, { status: 200 }) }) as never;

const student: Schemas['HouseholdStudentResponse'] = {
  studentId: 's1',
  firstName: 'Олеся',
  grade: 3,
  enrollments: [
    {
      enrollmentId: 'e1',
      subjectCode: 'UKR_LANGUAGE',
      subjectName: 'Українська мова',
      grade: 3,
      status: 'ACTIVE',
      curriculumOptions: [],
      textbookOptions: [],
    },
  ],
};
const lesson = {
  lesson: {
    id: 'l1',
    kind: 'LESSON',
    title: 'Корінь слова',
    label: '§5',
    ordinal: 1,
    firstPage: 10,
    lastPage: 11,
  },
  childCount: 2,
};

describe('TasksPage', () => {
  afterEach(() => vi.restoreAllMocks());

  it('asks for a task on a lesson and shows the failed request reason', async () => {
    const requests: Schemas['TaskGenerationResponse'][] = [];
    const get = vi.spyOn(client, 'GET').mockImplementation(((path: string) => {
      if (path === '/students') return ok([student]);
      if (path === '/materials') return ok([lesson]);
      if (path === '/students/{id}/task-generations') return ok([...requests]);
      return ok([]);
    }) as never);
    const post = vi.spyOn(client, 'POST').mockImplementation(() => {
      requests.push({
        id: 'r1',
        status: 'FAILED',
        studentId: 's1',
        enrollmentId: 'e1',
        lessonMaterialId: 'l1',
        lessonTitle: 'Корінь слова',
        difficulty: 4,
        mode: 'EXAMINER',
        errorCode: 'GENERATION_INVALID',
        createdAt: '2026-12-22T10:00:00Z',
      });
      return ok(requests[0]);
    });
    render(
      <MemoryRouter>
        <TasksPage />
      </MemoryRouter>,
    );
    await userEvent.selectOptions(
      await screen.findByLabelText('Урок'),
      await screen.findByRole('option', { name: '§5 Корінь слова' }),
    );
    await userEvent.selectOptions(screen.getByLabelText('Складність'), '4');
    await userEvent.selectOptions(screen.getByLabelText('Режим'), 'EXAMINER');
    await userEvent.click(screen.getByRole('button', { name: 'Створити завдання' }));
    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/students/{id}/task-generations', {
        params: { path: { id: 's1' } },
        body: { enrollmentId: 'e1', lessonMaterialId: 'l1', difficulty: 4, mode: 'EXAMINER' },
      }),
    );
    expect(await screen.findByText(/ШІ двічі склав некоректне завдання/)).toBeInTheDocument();
    expect(get).toHaveBeenCalledWith('/materials', {
      params: { query: { subjectCode: 'UKR_LANGUAGE', grade: 3 } },
    });
  });

  it('offers only started subjects and points to «Програми» for a pending one', async () => {
    vi.spyOn(client, 'GET').mockImplementation(((path: string) => {
      if (path === '/students')
        return ok([
          {
            ...student,
            enrollments: [
              ...student.enrollments,
              {
                enrollmentId: 'e2',
                subjectCode: 'MATH',
                subjectName: 'Математика',
                grade: 3,
                status: 'PENDING_CURRICULUM',
                curriculumOptions: [],
                textbookOptions: [],
              },
            ],
          },
        ]);
      return ok([]);
    }) as never);
    render(
      <MemoryRouter>
        <TasksPage />
      </MemoryRouter>,
    );
    expect(await screen.findByText(/Ще не розпочато: Математика/)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Розпочати на сторінці «Програми»' })).toHaveAttribute(
      'href',
      '/curricula',
    );
    const subjects = screen.getByLabelText('Предмет');
    expect(Array.from((subjects as HTMLSelectElement).options).map((o) => o.value)).toEqual(['e1']);
  });
});
