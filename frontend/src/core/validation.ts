import { passwordError, validateSignUp, type FieldErrors } from '@sanath-upadhya/auth/core';
import type { RegisterRequest } from './api/types';

// The sign-in rules come from @sanath-upadhya/auth; the game adds the Terms tick and the
// change-password form. The server stays authoritative and its messages are shown too.

export {
  validateEmail,
  validateLogin,
  validateNewPassword,
  type FieldErrors,
  type NewPasswordInput,
} from '@sanath-upadhya/auth/core';

export function validateRegistration(input: RegisterRequest): FieldErrors<RegisterRequest> {
  const errors: FieldErrors<RegisterRequest> = validateSignUp(input);
  if (!input.acceptTerms) errors.acceptTerms = TERMS_REQUIRED;
  return errors;
}

export const TERMS_REQUIRED =
  "Please confirm you're 18 or older and agree to the Terms and Privacy policy";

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
