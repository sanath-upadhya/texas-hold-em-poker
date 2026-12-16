import { describe, expect, it } from 'vitest';
import { readProblem } from './problem.ts';

describe('readProblem', () => {
  it('reads the problem detail from the body', () => {
    const error = Object.assign(new Error('Incorrect code'), {
      status: 400,
      body: { detail: 'Incorrect code', attemptsRemaining: 3, errors: { code: 'bad' }, field: 'x' },
    });
    const problem = readProblem(error);
    expect(problem?.status).toBe(400);
    expect(problem?.message).toBe('Incorrect code');
    expect(problem?.fieldErrors).toEqual({ code: 'bad' });
    expect(problem?.field).toBe('x');
    expect(problem?.number('attemptsRemaining')).toBe(3);
    expect(problem?.number('retryAfterSeconds')).toBeUndefined();
  });

  it('prefers fields the error already split out', () => {
    const problem = readProblem({ status: 409, fieldErrors: { email: 'taken' }, field: 'email' });
    expect(problem?.fieldErrors).toEqual({ email: 'taken' });
    expect(problem?.field).toBe('email');
    expect(problem?.message).toBe('Request failed (409)');
  });

  it('is null for errors without a status', () => {
    expect(readProblem(new Error('offline'))).toBeNull();
    expect(readProblem(undefined)).toBeNull();
  });
});
