import { describe, expect, it, vi } from 'vitest';
import { json, mockFetch } from '../../test/helpers';
import { createApiClient } from './client';
import { ApiError, NetworkError } from './errors';

/** Awaits a request that is expected to fail and returns its ApiError. */
async function failure(request: Promise<unknown>): Promise<ApiError> {
  return (await request.catch((e: unknown) => e)) as ApiError;
}

function client(token: string | null = null) {
  const onUnauthorized = vi.fn();
  const api = createApiClient({ getToken: () => token, onUnauthorized });
  return { api, onUnauthorized };
}

describe('createApiClient', () => {
  it('sends JSON and the bearer token, and parses the response', async () => {
    const fetch = mockFetch(() => json(200, { ok: true }));
    const { api } = client('abc');

    await expect(api('/api/x', { method: 'POST', json: { a: 1 } })).resolves.toEqual({ ok: true });

    const [, init] = fetch.mock.calls[0];
    const headers = new Headers(init?.headers);
    expect(headers.get('Authorization')).toBe('Bearer abc');
    expect(headers.get('Content-Type')).toBe('application/json');
    expect(init?.body).toBe('{"a":1}');
  });

  it('omits Authorization when signed out', async () => {
    const fetch = mockFetch(() => json(200, {}));
    await client(null).api('/api/x');
    expect(new Headers(fetch.mock.calls[0][1]?.headers).has('Authorization')).toBe(false);
  });

  it('turns problem details into ApiError with field errors', async () => {
    mockFetch(() =>
      json(400, { status: 400, detail: 'Validation failed', errors: { username: 'too short' } }),
    );
    const error = await failure(client().api('/api/x'));
    expect(error).toBeInstanceOf(ApiError);
    expect(error.status).toBe(400);
    expect(error.message).toBe('Validation failed');
    expect(error.fieldErrors).toEqual({ username: 'too short' });
  });

  it('reports the conflicting field on 409', async () => {
    mockFetch(() => json(409, { detail: 'Username is already taken', field: 'username' }));
    const error = await failure(client().api('/api/x'));
    expect(error.field).toBe('username');
  });

  it('signs out on 401 only when a token was sent', async () => {
    mockFetch(() => json(401, { detail: 'Invalid username or password' }));

    const signedOut = client(null);
    await signedOut.api('/api/auth/login').catch(() => {});
    expect(signedOut.onUnauthorized).not.toHaveBeenCalled();

    const signedIn = client('expired');
    await signedIn.api('/api/users/me').catch(() => {});
    expect(signedIn.onUnauthorized).toHaveBeenCalledOnce();
  });

  it('copes with a non-JSON error body', async () => {
    mockFetch(
      () => new Response('<html>Bad gateway</html>', { status: 502, statusText: 'Bad Gateway' }),
    );
    const error = await failure(client().api('/api/x'));
    expect(error).toBeInstanceOf(ApiError);
    expect(error.message).toBe('Bad Gateway');
  });

  it('throws NetworkError when the server is unreachable', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(() => Promise.reject(new TypeError('Failed to fetch'))),
    );
    await expect(client().api('/api/x')).rejects.toBeInstanceOf(NetworkError);
  });
});
