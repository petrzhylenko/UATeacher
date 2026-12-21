import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { client } from '../api/client';
import type { Run } from '../components/onboarding/shared';
import { OnboardingPage } from './OnboardingPage';

type Steps = Run['steps'];
const empty = { status: 'NOT_STARTED' as const, errors: [] };
const valid = <D,>(data: D) => ({ status: 'VALID' as const, errors: [], data });

function run(patch: Partial<Steps> = {}, version = 3, complete = false): Run {
  return {
    id: 'r1',
    status: 'IN_PROGRESS',
    version,
    allowedActions: complete ? ['SAVE', 'COMPLETE', 'DISCARD'] : ['SAVE', 'DISCARD'],
    steps: {
      student: empty,
      credentials: empty,
      subjects: empty,
      availability: empty,
      consents: empty,
      ...patch,
    },
  };
}

const allValid: Steps = {
  student: valid({ firstName: 'Олеся', currentGrade: 4 }),
  credentials: valid({ username: 'olesia', passwordSet: true }),
  subjects: valid({ subjects: [{ subjectCode: 'MATH' }] }),
  availability: valid({
    windows: [{ weekday: 1, startTime: '15:30', endTime: '18:00', kind: 'LEARNING_AVAILABLE' as const }],
    dailyLearningCapMinutes: 120,
  }),
  consents: valid({ granted: [], dataNoticeAcknowledged: true, dataNoticeVersion: 'v1' }),
};

const ok = (data?: unknown) =>
  Promise.resolve({
    data,
    response: new Response(null, { status: data === undefined ? 204 : 200 }),
  }) as never;

function stubGet(current: Run) {
  return vi.spyOn(client, 'GET').mockImplementation(((path: string) => {
    if (path === '/onboarding') return ok(current);
    return ok([]);
  }) as never);
}

function renderPage(onCompleted = vi.fn()) {
  render(
    <MemoryRouter>
      <OnboardingPage onCompleted={onCompleted} />
    </MemoryRouter>,
  );
  return onCompleted;
}

describe('OnboardingPage', () => {
  afterEach(() => vi.restoreAllMocks());

  it('resumes at the first unfinished step and shows its saved errors', async () => {
    stubGet(
      run({
        student: valid({ firstName: 'Олеся', currentGrade: 4 }),
        credentials: {
          status: 'INVALID',
          errors: [{ field: 'username', code: 'USERNAME_TAKEN' }],
          data: { username: 'olesia', passwordSet: false },
        },
      }),
    );
    renderPage();
    expect(await screen.findByRole('heading', { name: 'Вхід' })).toBeInTheDocument();
    expect(screen.getByDisplayValue('olesia')).toBeInTheDocument();
    expect(screen.getByText('Це імʼя користувача вже зайняте.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Учень/ })).toHaveTextContent('готово');
  });

  it('saves a step with the run version and moves on when it is valid', async () => {
    stubGet(run());
    const put = vi
      .spyOn(client, 'PUT')
      .mockImplementation(() => ok(run({ student: valid({ firstName: 'Олеся', currentGrade: 4 }) }, 4)));
    renderPage();
    await userEvent.type(await screen.findByLabelText('Імʼя'), 'Олеся');
    await userEvent.selectOptions(screen.getByLabelText('Клас'), '4');
    await userEvent.click(screen.getByRole('button', { name: 'Зберегти й далі' }));
    await waitFor(() =>
      expect(put).toHaveBeenCalledWith('/onboarding/steps/student', {
        params: { header: { 'If-Match': '"3"' } },
        body: { firstName: 'Олеся', lastName: undefined, birthDate: undefined, currentGrade: 4 },
      }),
    );
    expect(await screen.findByRole('heading', { name: 'Вхід' })).toBeInTheDocument();
  });

  it('does not send mismatched passwords', async () => {
    stubGet(run({ student: valid({ firstName: 'Олеся', currentGrade: 4 }) }));
    const put = vi.spyOn(client, 'PUT');
    renderPage();
    await userEvent.type(await screen.findByLabelText('Пароль'), 'довге-гасло-1');
    await userEvent.type(screen.getByLabelText('Пароль ще раз'), 'довге-гасло-2');
    await userEvent.click(screen.getByRole('button', { name: 'Зберегти й далі' }));
    expect(screen.getByText('Паролі не збігаються.')).toBeInTheDocument();
    expect(put).not.toHaveBeenCalled();
  });

  it('finishes from the review when every step is valid', async () => {
    stubGet(run(allValid, 7, true));
    const post = vi
      .spyOn(client, 'POST')
      .mockImplementation(() =>
        ok({ studentId: 's1', activeEnrollmentIds: [], pendingEnrollmentIds: ['e1'] }),
      );
    const onCompleted = renderPage();
    expect(await screen.findByRole('heading', { name: 'Перевірка' })).toBeInTheDocument();
    expect(screen.getByText(/MATH — чекає на програму/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Завершити' }));
    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/onboarding/complete', {
        params: { header: { 'If-Match': '"7"' } },
      }),
    );
    expect(await screen.findByText('Обліковий запис учня створено.')).toBeInTheDocument();
    expect(onCompleted).toHaveBeenCalled();
  });

  it('keeps Finish disabled while a step is not done', async () => {
    stubGet(run({ ...allValid, consents: empty }));
    renderPage();
    await userEvent.click(await screen.findByRole('button', { name: /^Перевірка/ }));
    expect(screen.getByRole('button', { name: 'Завершити' })).toBeDisabled();
    expect(screen.getByText('Спершу заповніть усі кроки.')).toBeInTheDocument();
  });
});
