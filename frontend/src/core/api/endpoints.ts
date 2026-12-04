import type { ApiClient } from './client';
import type {
  AuthResponse,
  Avatar,
  LoginRequest,
  PendingRegistrationResponse,
  RegisterRequest,
  UserResponse,
  VerifyRegistrationRequest,
} from './types';

/** Typed calls for each backend endpoint. */
export function createEndpoints(api: ApiClient) {
  return {
    /** Step 1: emails a 6-digit code. No account exists until it is verified. */
    register: (body: RegisterRequest) =>
      api<PendingRegistrationResponse>('/api/auth/register', { method: 'POST', json: body }),
    /** Step 2: the right code within 10 minutes creates the account and logs in. */
    verifyRegistration: (body: VerifyRegistrationRequest) =>
      api<AuthResponse>('/api/auth/register/verify', { method: 'POST', json: body }),
    /** A new code with a fresh 10 minutes; the old one stops working. */
    resendCode: (registrationId: string) =>
      api<PendingRegistrationResponse>('/api/auth/register/resend', {
        method: 'POST',
        json: { registrationId },
      }),
    login: (body: LoginRequest) =>
      api<AuthResponse>('/api/auth/login', { method: 'POST', json: body }),
    me: () => api<UserResponse>('/api/users/me'),
    /** Switches to another preset avatar; returns the updated user. */
    updateAvatar: (avatar: Avatar) =>
      api<UserResponse>('/api/users/me/avatar', { method: 'PUT', json: { avatar } }),
  };
}

export type Endpoints = ReturnType<typeof createEndpoints>;
