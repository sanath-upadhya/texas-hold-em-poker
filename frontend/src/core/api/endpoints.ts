import type { ApiClient } from './client';
import type { AuthResponse, LoginRequest, RegisterRequest, UserResponse } from './types';

/** Typed calls for each backend endpoint. */
export function createEndpoints(api: ApiClient) {
  return {
    register: (body: RegisterRequest) =>
      api<AuthResponse>('/api/auth/register', { method: 'POST', json: body }),
    login: (body: LoginRequest) =>
      api<AuthResponse>('/api/auth/login', { method: 'POST', json: body }),
    me: () => api<UserResponse>('/api/users/me'),
  };
}

export type Endpoints = ReturnType<typeof createEndpoints>;
