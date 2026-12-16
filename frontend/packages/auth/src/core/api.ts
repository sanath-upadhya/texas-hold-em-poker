import type { CodeSent, SignedIn, SignUpInput } from './types.ts';

/**
 * Your app's JSON request function: sends `json` as the body, adds your sign-in, resolves with the
 * parsed body. On an error status it throws an error with `status` and, for the screens to show
 * field errors and counts, the problem detail as `body` (see `readProblem`).
 */
export type JsonFetch = <T>(path: string, init?: { method?: string; json?: unknown }) => Promise<T>;

/** What the screens call. `createAuthApi` is auth-starter's; adapt your own API to this shape. */
export interface AuthApi<U> {
  login(input: { login: string; password: string }): Promise<SignedIn<U>>;
  register(input: SignUpInput): Promise<CodeSent>;
  verifyRegistration(input: { id: string; code: string }): Promise<SignedIn<U>>;
  resendRegistrationCode(id: string): Promise<CodeSent>;
  /** Answers the same whether or not an account has the address. */
  forgotPassword(email: string): Promise<CodeSent>;
  resetPassword(input: { id: string; code: string; newPassword: string }): Promise<SignedIn<U>>;
  resendResetCode(id: string): Promise<CodeSent>;
}

/** auth-starter's endpoints (`POST /api/auth/...`); `base` is where it serves them. */
export function createAuthApi<U = { id: string; username: string }>(
  fetchJson: JsonFetch,
  base = '/api/auth',
): AuthApi<U> {
  const post = <T>(path: string, json: unknown) =>
    fetchJson<T>(base + path, { method: 'POST', json });
  return {
    login: (input) => post<SignedIn<U>>('/login', input),
    register: (input) => post<CodeSent>('/register', input),
    verifyRegistration: ({ id, code }) =>
      post<SignedIn<U>>('/register/verify', { registrationId: id, code }),
    resendRegistrationCode: (id) => post<CodeSent>('/register/resend', { registrationId: id }),
    forgotPassword: (email) => post<CodeSent>('/password-reset', { email }),
    resetPassword: ({ id, code, newPassword }) =>
      post<SignedIn<U>>('/password-reset/confirm', { resetId: id, code, newPassword }),
    resendResetCode: (id) => post<CodeSent>('/password-reset/resend', { resetId: id }),
  };
}
