import { describe, expect, it } from 'vitest';
import {
  validateChangePassword,
  validateLogin,
  validateNewPassword,
  validateRegistration,
} from './validation';

const good = {
  username: 'alice_1',
  email: 'alice@example.com',
  password: 'correct-horse',
  acceptTerms: true,
};

describe('validateRegistration', () => {
  it('accepts valid input', () => {
    expect(validateRegistration(good)).toEqual({});
  });

  it.each([
    ['ab', 'Must be 3–32 characters'],
    ['a'.repeat(33), 'Must be 3–32 characters'],
    ['bad name!', 'Only letters, numbers and _'],
  ])('rejects username %j', (username, message) => {
    expect(validateRegistration({ ...good, username }).username).toBe(message);
  });

  it('rejects a bad email and a short password', () => {
    const errors = validateRegistration({ ...good, email: 'nope', password: 'short' });
    expect(errors.email).toBeDefined();
    expect(errors.password).toBe('Must be at least 8 characters');
  });

  it('counts password length in bytes like BCrypt does', () => {
    expect(validateRegistration({ ...good, password: 'é'.repeat(40) }).password).toMatch(
      /72 bytes/,
    );
  });
});

describe('validateLogin', () => {
  it('requires both fields', () => {
    expect(validateLogin({ login: ' ', password: '' })).toEqual({
      login: 'Enter your username or email',
      password: 'Enter your password',
    });
  });
});

describe('validateChangePassword', () => {
  const change = {
    currentPassword: 'correct-horse',
    newPassword: 'battery-staple',
    confirmPassword: 'battery-staple',
  };

  it('accepts valid input', () => {
    expect(validateChangePassword(change)).toEqual({});
  });

  it('needs the current password', () => {
    expect(validateChangePassword({ ...change, currentPassword: '' }).currentPassword).toBe(
      'Enter your current password',
    );
  });

  it('applies the sign-up rules to the new password', () => {
    expect(
      validateChangePassword({ ...change, newPassword: 'short', confirmPassword: 'short' })
        .newPassword,
    ).toBe('Must be at least 8 characters');
    const long = 'é'.repeat(40);
    expect(
      validateChangePassword({ ...change, newPassword: long, confirmPassword: long }).newPassword,
    ).toMatch(/72 bytes/);
  });

  it('refuses the same password and a confirmation that differs', () => {
    expect(
      validateChangePassword({
        ...change,
        newPassword: 'correct-horse',
        confirmPassword: 'correct-horse',
      }).newPassword,
    ).toBe('Must be different from your current password');
    expect(
      validateChangePassword({ ...change, confirmPassword: 'battery-stapl' }).confirmPassword,
    ).toBe("Passwords don't match");
  });
});

describe('validateNewPassword', () => {
  it('accepts a valid password typed twice', () => {
    expect(
      validateNewPassword({ newPassword: 'battery-staple', confirmPassword: 'battery-staple' }),
    ).toEqual({});
  });

  it('applies the sign-up rules and needs matching confirmation', () => {
    expect(validateNewPassword({ newPassword: 'short', confirmPassword: 'short' })).toEqual({
      newPassword: 'Must be at least 8 characters',
    });
    expect(
      validateNewPassword({ newPassword: 'battery-staple', confirmPassword: 'battery' })
        .confirmPassword,
    ).toBe("Passwords don't match");
  });
});
