import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { studentClient } from '../../api/client';
import { StudentApp } from './StudentApp';

const me = { studentId: 's1', firstName: 'Олеся', grade: 4, timezone: 'Europe/Kyiv', locale: 'uk' };

describe('StudentApp', () => {
  afterEach(() => vi.restoreAllMocks());

  it('logs the student in and greets them', async () => {
    let loggedIn = false;
    vi.spyOn(studentClient, 'GET').mockImplementation(((path: string) =>
      loggedIn
        ? Promise.resolve({ data: path === '/me' ? me : [], response: new Response(null, { status: 200 }) })
        : Promise.resolve({
            error: { status: 401, code: 'UNAUTHENTICATED' },
            response: new Response(null, { status: 401 }),
          })) as never);
    const post = vi.spyOn(studentClient, 'POST').mockImplementation(() => {
      loggedIn = true;
      return Promise.resolve({ data: me, response: new Response(null, { status: 200 }) }) as never;
    });
    render(
      <MemoryRouter initialEntries={['/student']}>
        <StudentApp />
      </MemoryRouter>,
    );
    await userEvent.type(await screen.findByLabelText('Імʼя користувача'), 'Olesia');
    await userEvent.type(screen.getByLabelText('Пароль'), 'сонечко');
    await userEvent.click(screen.getByRole('button', { name: 'Увійти' }));
    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/auth/login', { body: { username: 'olesia', password: 'сонечко' } }),
    );
    expect(await screen.findByText('Привіт, Олеся!')).toBeInTheDocument();
    expect(await screen.findByText(/Завдань поки немає/)).toBeInTheDocument();
  });
});
