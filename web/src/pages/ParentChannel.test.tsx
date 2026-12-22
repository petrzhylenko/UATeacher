import { fireEvent, render, screen } from '@testing-library/react';
import { client } from '../api/client';
import { ParentChannelPage } from './ParentChannelPage';

const ok = (data: unknown) =>
  Promise.resolve({ data, response: new Response(null, { status: 200 }) }) as never;

describe('ParentChannelPage', () => {
  afterEach(() => vi.restoreAllMocks());

  it('shows a pairing code, the bound chats, reports and notifications', async () => {
    vi.spyOn(client, 'GET').mockImplementation(((path: string) => {
      if (path === '/channel-bindings')
        return ok([
          {
            bindingId: 'b1',
            parentName: 'Мама',
            channel: 'TELEGRAM',
            status: 'VERIFIED',
            createdAt: '2026-12-22T10:00:00Z',
            verifiedAt: '2026-12-22T10:01:00Z',
            mine: true,
          },
        ]);
      if (path === '/notifications')
        return ok([
          {
            notificationId: 'n1',
            type: 'TASK_BLOCKED',
            status: 'SENT',
            parentName: 'Мама',
            body: '⛔ Олеся: завдання «Корінь слова» чекає',
            attempts: 1,
            createdAt: '2026-12-22T11:00:00Z',
          },
        ]);
      if (path === '/reports')
        return ok([
          {
            reportId: 'r1',
            studentId: 's1',
            studentName: 'Олеся',
            reportType: 'DAILY',
            periodFrom: '2026-12-21T22:00:00Z',
            periodTo: '2026-12-22T18:00:00Z',
            status: 'SENT',
            createdAt: '2026-12-22T18:00:00Z',
          },
        ]);
      return ok({ summary: {}, facts: {}, text: '📘 Звіт за 22.12.2026 — Олеся' });
    }) as never);
    const post = vi
      .spyOn(client, 'POST')
      .mockImplementation(() =>
        ok({ bindingId: 'b2', code: 'ABCD-EFGH', expiresAt: '2026-12-22T12:15:00Z', botUsername: 'uat_bot' }),
      );
    const del = vi.spyOn(client, 'DELETE').mockImplementation(() => ok(undefined));
    render(<ParentChannelPage />);

    expect(await screen.findByText(/Олеся: завдання «Корінь слова» чекає/)).toBeInTheDocument();
    expect(screen.getAllByText(/надіслано/)).toHaveLength(2);
    fireEvent.click(screen.getByRole('button', { name: 'Отримати код для підключення' }));
    expect(await screen.findByText('ABCD-EFGH')).toBeInTheDocument();
    expect(screen.getByText(/@uat_bot/)).toBeInTheDocument();
    expect(post).toHaveBeenCalledWith('/telegram/pairing-codes');

    fireEvent.click(screen.getByRole('button', { name: 'Показати' }));
    expect(await screen.findByText(/Звіт за 22\.12\.2026/)).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Відключити' }));
    expect(del).toHaveBeenCalledWith('/channel-bindings/{id}', { params: { path: { id: 'b1' } } });
  });
});
