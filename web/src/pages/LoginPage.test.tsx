import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { client } from '../api/client';
import { LoginPage } from './LoginPage';

const ok = (data: unknown) =>
  Promise.resolve({ data, response: new Response(null, { status: 200 }) }) as never;
const me = {
  parentId: 'p1',
  displayName: 'Батьки',
  roles: ['PARENT'],
  householdId: 'h1',
  timezone: 'Europe/Kyiv',
  onboardingComplete: true,
};

describe('LoginPage', () => {
  afterEach(() => vi.restoreAllMocks());

  async function enterPassword() {
    await userEvent.type(screen.getByLabelText('Електронна пошта'), 'parent@test.local');
    await userEvent.type(screen.getByLabelText('Пароль'), 'довгий-пароль');
    await userEvent.click(screen.getByRole('button', { name: 'Далі' }));
  }

  it('sets up the authenticator at the first login', async () => {
    const post = vi.spyOn(client, 'POST').mockImplementation(((path: string) => {
      if (path === '/auth/login')
        return ok({ challengeId: 'c1', totpRequired: false, totpSetupRequired: true });
      if (path === '/auth/totp-setup')
        return ok({
          secret: 'JBSWY3DPEHPK3PXP',
          otpauthUri: 'otpauth://totp/UATeacher:x?secret=JBSWY3DPEHPK3PXP',
        });
      return ok(me);
    }) as never);
    const onLoggedIn = vi.fn();
    render(<LoginPage onLoggedIn={onLoggedIn} />);
    await enterPassword();
    expect(await screen.findByText('JBSWY3DPEHPK3PXP')).toBeInTheDocument();
    expect(await screen.findByAltText('QR-код для застосунку-автентифікатора')).toBeInTheDocument();
    await userEvent.type(screen.getByLabelText('Код із застосунку-автентифікатора'), '12a3456');
    await userEvent.click(screen.getByRole('button', { name: 'Увійти' }));
    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/auth/totp-setup/confirm', {
        body: { challengeId: 'c1', code: '123456' },
      }),
    );
    expect(onLoggedIn).toHaveBeenCalledWith(me);
  });

  it('asks for the code when the authenticator is already set up', async () => {
    const post = vi
      .spyOn(client, 'POST')
      .mockImplementation(((path: string) =>
        path === '/auth/login'
          ? ok({ challengeId: 'c2', totpRequired: true, totpSetupRequired: false })
          : ok(me)) as never);
    render(<LoginPage onLoggedIn={vi.fn()} />);
    await enterPassword();
    await userEvent.type(await screen.findByLabelText('Код із застосунку-автентифікатора'), '654321');
    await userEvent.click(screen.getByRole('button', { name: 'Увійти' }));
    await waitFor(() =>
      expect(post).toHaveBeenCalledWith('/auth/totp', { body: { challengeId: 'c2', code: '654321' } }),
    );
    expect(post).toHaveBeenCalledWith('/auth/login', {
      body: { email: 'parent@test.local', password: 'довгий-пароль' },
    });
  });

  it('shows a wrong password', async () => {
    vi.spyOn(client, 'POST').mockImplementation(
      () =>
        Promise.resolve({
          error: { status: 401, code: 'INVALID_CREDENTIALS' },
          response: new Response(null, { status: 401 }),
        }) as never,
    );
    render(<LoginPage onLoggedIn={vi.fn()} />);
    await enterPassword();
    expect(await screen.findByText('Неправильне імʼя користувача або пароль.')).toBeInTheDocument();
  });
});
