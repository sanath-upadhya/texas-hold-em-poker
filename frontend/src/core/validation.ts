import type { RegisterRequest } from './api/types';

// Mirrors the backend rules (RegisterRequest, ChangePasswordRequest, ResetPasswordRequest) so users see
// problems before submitting.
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
  const email = validateEmail(input.email);
  if (email) errors.email = email;
  const password = passwordError(input.password);
  if (password) errors.password = password;
  if (!input.acceptTerms) errors.acceptTerms = TERMS_REQUIRED;
  return errors;
}

export const TERMS_REQUIRED =
  "Please confirm you're 18 or older and agree to the Terms and Privacy policy";

export function validateEmail(email: string): string | undefined {
  return EMAIL_PATTERN.test(email.trim()) ? undefined : 'Enter a valid email address';
}

export interface NewPasswordInput {
  newPassword: string;
  confirmPassword: string;
}

/** A new password (sign-up rules) typed twice. */
export function validateNewPassword(input: NewPasswordInput): FieldErrors<NewPasswordInput> {
  const errors: FieldErrors<NewPasswordInput> = {};
  const newPassword = passwordError(input.newPassword);
  if (newPassword) errors.newPassword = newPassword;
  if (input.confirmPassword !== input.newPassword) errors.confirmPassword = "Passwords don't match";
  return errors;
}

export function validateLogin(input: { login: string; password: string }) {
  const errors: { login?: string; password?: string } = {};
  if (!input.login.trim()) errors.login = 'Enter your username or email';
  if (!input.password) errors.password = 'Enter your password';
  return errors;
}

export interface ChangePasswordInput {
  currentPassword: string;
  newPassword: string;
  confirmPassword: string;
}

export function validateChangePassword(
  input: ChangePasswordInput,
): FieldErrors<ChangePasswordInput> {
  const errors: FieldErrors<ChangePasswordInput> = {};
  if (!input.currentPassword) errors.currentPassword = 'Enter your current password';
  const newPassword = passwordError(input.newPassword);
  if (newPassword) {
    errors.newPassword = newPassword;
  } else if (input.newPassword === input.currentPassword) {
    errors.newPassword = 'Must be different from your current password';
  }
  if (input.confirmPassword !== input.newPassword) errors.confirmPassword = "Passwords don't match";
  return errors;
}

function passwordError(password: string): string | undefined {
  if (password.length < 8) return 'Must be at least 8 characters';
  if (new TextEncoder().encode(password).length > MAX_PASSWORD_BYTES) {
    return 'Too long (maximum 72 bytes)';
  }
  return undefined;
}
