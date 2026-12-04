import { describe, expect, it } from 'vitest';
import { validateLogin, validateNewPassword, validateRegistration } from './validation';

const good = { username: 'alice_1', email: 'alice@example.com', password: 'correct-horse' };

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
