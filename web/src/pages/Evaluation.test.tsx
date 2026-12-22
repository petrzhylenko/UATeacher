import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { client, studentClient, type Schemas, type StudentSchemas } from '../api/client';
import { ParentEvaluation } from './ParentEvaluation';
import { EvaluationResult } from './student/EvaluationResult';

const ok = (data: unknown, status = 200) =>
  Promise.resolve({ data, response: new Response(null, { status }) }) as never;

const items: StudentSchemas['StudentTaskItem'][] = [
  { id: 'i1', ordinal: 1, itemType: 'SINGLE_CHOICE', text: '?', options: ['a', 'b'], points: 2 },
  { id: 'i2', ordinal: 2, itemType: 'FREE_TEXT', text: 'Поясни.', options: [], points: 2 },
];

describe('evaluation', () => {
  afterEach(() => vi.restoreAllMocks());

  it('shows the student result with marks per item and the mistakes, after the pending check', async () => {
    const completed: StudentSchemas['StudentEvaluationResponse'] = {
      attemptId: 'a1',
      status: 'COMPLETED',
      totalScore: 75,
      grade12: 8,
      outcome: 'PASS',
      explanation: 'Правильно виконано завдань: 1 з 2. Молодець.',
      recommendedNextAction: 'ADVANCE',
      items: [
        { itemId: 'i1', points: 2, maxPoints: 2, correct: true },
        { itemId: 'i2', points: 1, maxPoints: 2, correct: false },
      ],
      errors: [{ itemId: 'i2', name: 'Орфографічна помилка', quote: 'звати', correction: 'звуть' }],
    };
    const get = vi
      .spyOn(studentClient, 'GET')
      .mockImplementationOnce(() => ok({ attemptId: 'a1', status: 'PENDING', items: [], errors: [] }))
      .mockImplementation(() => ok(completed));
    vi.useFakeTimers({ shouldAdvanceTime: true });
    render(<EvaluationResult attemptId="a1" items={items} />);
    expect(await screen.findByText('Роботу перевіряють…')).toBeInTheDocument();
    await vi.advanceTimersByTimeAsync(3100);
    expect(await screen.findByRole('heading', { name: /Оцінка 8 · зараховано/ })).toBeInTheDocument();
    vi.useRealTimers();
    expect(get).toHaveBeenCalledTimes(2);
    expect(screen.getByText(/Завдання 1: 2 з 2/)).toHaveTextContent('✓');
    expect(screen.getByText(/Завдання 2: 1 з 2/)).toHaveTextContent('✗');
    expect(screen.getByText('Орфографічна помилка')).toBeInTheDocument();
    expect(screen.getByText(/«звати» → «звуть»/)).toBeInTheDocument();
  });

  it('lets the parent ask for another check after a failed one', async () => {
    const failed: Schemas['ParentEvaluationResponse'] = {
      evaluationId: 'e1',
      kind: 'PRIMARY',
      status: 'FAILED_TECHNICAL',
      rechecked: false,
      sampleCount: 1,
      failureCode: 'AI_UNAVAILABLE',
      startedAt: '2026-12-22T10:00:00Z',
      criteria: [],
      items: [],
      errors: [],
      retryable: true,
    };
    const post = vi.spyOn(client, 'POST').mockImplementation(() => ok(undefined, 202));
    const onRetried = vi.fn();
    render(<ParentEvaluation attemptId="a1" evaluation={failed} items={[]} onRetried={onRetried} />);
    expect(screen.getByText('Перевірка не вдалася')).toBeInTheDocument();
    expect(screen.getByText(/причина: AI_UNAVAILABLE/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Перевірити ще раз' }));
    await waitFor(() => expect(onRetried).toHaveBeenCalled());
    expect(post).toHaveBeenCalledWith('/attempts/{id}/evaluations', { params: { path: { id: 'a1' } } });
  });
});
