import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { client, type Schemas } from '../api/client';
import { TaskGating } from './TaskGating';

const ok = (data: unknown, status = 200) =>
  Promise.resolve({ data, response: new Response(null, { status }) }) as never;

describe('TaskGating', () => {
  afterEach(() => vi.restoreAllMocks());

  it('shows the missing prerequisites and lets the parent unblock with a reason', async () => {
    const gate: Schemas['GatingCheckResponse'] = {
      studentId: 's1',
      canStart: false,
      unmet: [
        {
          competencyId: 'c1',
          competencyCode: 'UKR-3-07',
          prerequisiteId: 'p1',
          prerequisiteCode: 'UKR-2-04',
          prerequisiteStatement: 'Розрізняє корінь і закінчення',
          level: 'NOT_ASSESSED',
        },
      ],
    };
    vi.spyOn(client, 'GET').mockImplementation(() => ok(gate));
    const post = vi.spyOn(client, 'POST').mockImplementation(() => ok({}, 201));
    const onUnblocked = vi.fn();
    render(<TaskGating taskId="t1" onUnblocked={onUnblocked} />);
    expect(await screen.findByText('Розрізняє корінь і закінчення', { exact: false })).toBeInTheDocument();
    expect(screen.getByText(/Ще не перевірено/)).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Дозволити UKR-3-07 без цих вмінь' }));
    const confirm = screen.getByRole('button', { name: 'Дозволити' });
    expect(confirm).toBeDisabled();
    fireEvent.change(screen.getByLabelText(/Причина/), { target: { value: ' Вивчали в школі ' } });
    fireEvent.click(confirm);
    await waitFor(() => expect(onUnblocked).toHaveBeenCalled());
    expect(post).toHaveBeenCalledWith('/students/{id}/gating-overrides', {
      params: { path: { id: 's1' } },
      body: { competencyId: 'c1', reason: 'Вивчали в школі' },
    });
  });

  it('shows nothing when the task may start', async () => {
    const get = vi
      .spyOn(client, 'GET')
      .mockImplementation(() => ok({ studentId: 's1', canStart: true, unmet: [] }));
    const { container } = render(<TaskGating taskId="t1" onUnblocked={() => {}} />);
    await waitFor(() => expect(get).toHaveBeenCalled());
    expect(container).toBeEmptyDOMElement();
  });
});
