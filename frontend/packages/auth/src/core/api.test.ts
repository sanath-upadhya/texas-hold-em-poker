import { describe, expect, it, vi } from 'vitest';
import { createAuthApi, type JsonFetch } from './api.ts';

describe('createAuthApi', () => {
  it("calls auth-starter's endpoints with its field names", async () => {
    const fetchJson = vi.fn(async () => ({})) as unknown as JsonFetch & ReturnType<typeof vi.fn>;
    const api = createAuthApi(fetchJson, '/auth');

    await api.login({ login: 'alice', password: 'pw' });
    await api.register({ username: 'alice', email: 'a@x.io', password: 'pw', inviteCode: 'X' });
    await api.verifyRegistration({ id: 'r1', code: '123456' });
    await api.resendRegistrationCode('r1');
    await api.forgotPassword('a@x.io');
    await api.resetPassword({ id: 's1', code: '654321', newPassword: 'new-pass' });
    await api.resendResetCode('s1');

    expect(fetchJson.mock.calls).toEqual([
      ['/auth/login', { method: 'POST', json: { login: 'alice', password: 'pw' } }],
      [
        '/auth/register',
        {
          method: 'POST',
          json: { username: 'alice', email: 'a@x.io', password: 'pw', inviteCode: 'X' },
        },
      ],
      ['/auth/register/verify', { method: 'POST', json: { registrationId: 'r1', code: '123456' } }],
      ['/auth/register/resend', { method: 'POST', json: { registrationId: 'r1' } }],
      ['/auth/password-reset', { method: 'POST', json: { email: 'a@x.io' } }],
      [
        '/auth/password-reset/confirm',
        { method: 'POST', json: { resetId: 's1', code: '654321', newPassword: 'new-pass' } },
      ],
      ['/auth/password-reset/resend', { method: 'POST', json: { resetId: 's1' } }],
    ]);
  });
});
