import { fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { client, studentClient, type Schemas, type StudentSchemas } from '../../api/client';
import { Diagnostics } from '../Diagnostics';
import { StudentDiagnostic } from './StudentDiagnostic';

const ok = (data: unknown) =>
  Promise.resolve({ data, response: new Response(null, { status: 200 }) }) as never;

const session = (over: Partial<StudentSchemas['StudentDiagnosticSession']>) =>
  ({
    sessionId: 's1',
    subjectName: 'Українська мова',
    status: 'IN_PROGRESS',
    itemBudget: 12,
    itemsAnswered: 0,
    needsSelfReport: false,
    topics: [],
    generating: false,
    failed: false,
    ...over,
  }) as StudentSchemas['StudentDiagnosticSession'];

const item: StudentSchemas['StudentTaskItem'] = {
  id: 'i1',
  ordinal: 1,
  itemType: 'SINGLE_CHOICE',
  text: 'Спільнокореневе до «ліс»?',
  options: ['лисиця', 'лісовий'],
  points: 1,
};

describe('StudentDiagnostic', () => {
  afterEach(() => vi.restoreAllMocks());

  it('sends the self-report, then asks one question at a time without feedback', async () => {
    vi.spyOn(studentClient, 'GET').mockImplementation(() =>
      ok({ session: session({ needsSelfReport: true, topics: [{ nodeId: 'n1', title: 'Будова слова' }] }) }),
    );
    const post = vi
      .spyOn(studentClient, 'POST')
      .mockImplementationOnce(() => ok(session({ item })))
      .mockImplementationOnce(() => ok(session({ status: 'COMPLETED', itemsAnswered: 1 })));
    render(
      <MemoryRouter>
        <StudentDiagnostic />
      </MemoryRouter>,
    );
    fireEvent.click(await screen.findByRole('checkbox', { name: 'Будова слова' }));
    fireEvent.click(screen.getByRole('button', { name: 'Почати перевірку' }));
    expect(post).toHaveBeenCalledWith('/diagnostics/{id}/self-report', {
      params: { path: { id: 's1' } },
      body: { nodeIds: ['n1'] },
    });
    expect(await screen.findByText('Питання 1 з 12')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('radio', { name: 'лісовий' }));
    fireEvent.click(screen.getByRole('button', { name: 'Далі' }));
    expect(await screen.findByText(/Перевірку завершено/)).toBeInTheDocument();
    expect(post).toHaveBeenLastCalledWith('/diagnostics/{id}/items/{itemId}/answer', {
      params: { path: { id: 's1', itemId: 'i1' } },
      body: { answer: { selectedOptions: [1] } },
    });
    expect(screen.queryByText(/правильн/i)).not.toBeInTheDocument();
  });

  it('offers a retry when a question could not be prepared', async () => {
    vi.spyOn(studentClient, 'GET').mockImplementation(() => ok({ session: session({ failed: true }) }));
    const post = vi.spyOn(studentClient, 'POST').mockImplementation(() => ok(session({ item })));
    render(
      <MemoryRouter>
        <StudentDiagnostic />
      </MemoryRouter>,
    );
    fireEvent.click(await screen.findByRole('button', { name: 'Спробувати ще раз' }));
    expect(post).toHaveBeenCalledWith('/diagnostics/{id}/resume', { params: { path: { id: 's1' } } });
    expect(await screen.findByText('Питання 1 з 12')).toBeInTheDocument();
  });
});

describe('Diagnostics (parent)', () => {
  afterEach(() => vi.restoreAllMocks());

  it('lists results per competency and starts a diagnostic for an active subject', async () => {
    const result: Schemas['DiagnosticSessionResponse'] = {
      sessionId: 's1',
      enrollmentId: 'e1',
      subjectName: 'Українська мова',
      status: 'COMPLETED',
      itemBudget: 12,
      itemsAnswered: 4,
      itemsPassed: 2,
      startedAt: '2026-12-22T10:00:00Z',
      generating: false,
      competencies: [
        {
          competencyId: 'c1',
          code: 'UKR-3-07',
          statement: 'Добирає спільнокореневі слова',
          results: [false, false],
          verdict: 'FAILED',
        },
      ],
    };
    vi.spyOn(client, 'GET').mockImplementation(() => ok([result]));
    const post = vi.spyOn(client, 'POST').mockImplementation(() => ok(result));
    render(
      <Diagnostics
        studentId="st1"
        enrollments={[
          {
            enrollmentId: 'e1',
            subjectCode: 'UKR',
            subjectName: 'Українська мова',
            grade: 3,
            status: 'ACTIVE',
            curriculumOptions: [],
            textbookOptions: [],
          },
        ]}
      />,
    );
    expect(await screen.findByText(/UKR-3-07 Добирає спільнокореневі слова — прогалина/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Запустити діагностику: Українська мова' }));
    expect(post).toHaveBeenCalledWith('/students/{id}/diagnostics', {
      params: { path: { id: 'st1' } },
      body: { enrollmentId: 'e1' },
    });
  });
});
