import type { RegisterRequest } from './api/types';

// Mirrors the backend rules (RegisterRequest) so users see problems before submitting.
// The server stays authoritative and its messages are shown too.

const USERNAME_PATTERN = /^[A-Za-z0-9_]+$/;
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const MAX_PASSWORD_BYTES = 72;

export type FieldErrors<T> = Partial<Record<keyof T, string>>;

export function validateRegistration(input: RegisterRequest): FieldErrors<RegisterRequest> {
  const errors: FieldErrors<RegisterRequest> = {};
  const username = input.username.trim();
  if (username.length < 3 || username.length > 32) {
    errors.username = 'Must be 3–32 characters';
  } else if (!USERNAME_PATTERN.test(username)) {
    errors.username = 'Only letters, numbers and _';
  }
  if (!EMAIL_PATTERN.test(input.email.trim())) {
    errors.email = 'Enter a valid email address';
  }
  if (input.password.length < 8) {
    errors.password = 'Must be at least 8 characters';
  } else if (new TextEncoder().encode(input.password).length > MAX_PASSWORD_BYTES) {
    errors.password = 'Too long (maximum 72 bytes)';
  }
  return errors;
}

export function validateLogin(input: { login: string; password: string }) {
  const errors: { login?: string; password?: string } = {};
  if (!input.login.trim()) errors.login = 'Enter your username or email';
  if (!input.password) errors.password = 'Enter your password';
  return errors;
}
