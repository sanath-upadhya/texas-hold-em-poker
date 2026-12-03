/**
 * An error response from the API, parsed from its RFC 9457 problem-detail body.
 * `fieldErrors` holds per-field validation messages (400); `field` names the clashing field (409).
 */
export class ApiError extends Error {
  readonly status: number;
  readonly fieldErrors: Record<string, string>;
  readonly field?: string;

  constructor(
    status: number,
    message: string,
    fieldErrors: Record<string, string> = {},
    field?: string,
  ) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.fieldErrors = fieldErrors;
    this.field = field;
  }

  static async fromResponse(response: Response): Promise<ApiError> {
    let body: { detail?: unknown; errors?: unknown; field?: unknown } = {};
    try {
      body = await response.json();
    } catch {
      // Not JSON (e.g. a proxy error page): fall back to the status text.
    }
    const detail =
      typeof body.detail === 'string' && body.detail
        ? body.detail
        : response.statusText || `Request failed (${response.status})`;
    const fieldErrors =
      body.errors && typeof body.errors === 'object'
        ? Object.fromEntries(
            Object.entries(body.errors as Record<string, unknown>).map(([k, v]) => [k, String(v)]),
          )
        : {};
    const field = typeof body.field === 'string' ? body.field : undefined;
    return new ApiError(response.status, detail, fieldErrors, field);
  }
}

/** Thrown when the server can't be reached at all. */
export class NetworkError extends Error {
  constructor() {
    super('Could not reach the server. Check your connection and try again.');
    this.name = 'NetworkError';
  }
}
