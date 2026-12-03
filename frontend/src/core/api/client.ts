import { ApiError, NetworkError } from './errors';

export interface ApiClientOptions {
  /** Base URL of the API. Empty means same origin (nginx or the Vite dev proxy forwards /api). */
  baseUrl?: string;
  /** Returns the current access token, if signed in. */
  getToken: () => string | null;
  /** Called when an authenticated request is rejected with 401 (token expired or revoked). */
  onUnauthorized: () => void;
}

export type ApiClient = <T>(path: string, init?: RequestInit & { json?: unknown }) => Promise<T>;

/** A small fetch wrapper: JSON in and out, bearer token, typed errors. */
export function createApiClient({
  baseUrl = '',
  getToken,
  onUnauthorized,
}: ApiClientOptions): ApiClient {
  return async function request<T>(
    path: string,
    { json, headers, ...init }: RequestInit & { json?: unknown } = {},
  ): Promise<T> {
    const token = getToken();
    const finalHeaders = new Headers(headers);
    finalHeaders.set('Accept', 'application/json');
    if (json !== undefined) finalHeaders.set('Content-Type', 'application/json');
    if (token) finalHeaders.set('Authorization', `Bearer ${token}`);

    let response: Response;
    try {
      response = await fetch(baseUrl + path, {
        ...init,
        headers: finalHeaders,
        body: json !== undefined ? JSON.stringify(json) : init.body,
      });
    } catch {
      throw new NetworkError();
    }

    if (!response.ok) {
      const error = await ApiError.fromResponse(response);
      // A 401 on a request that carried a token means the session is no longer valid.
      // (A 401 from the login endpoint itself is just "wrong password".)
      if (response.status === 401 && token) onUnauthorized();
      throw error;
    }
    if (response.status === 204) return undefined as T;
    return (await response.json()) as T;
  };
}
