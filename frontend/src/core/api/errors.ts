/**
 * An error response from the API, parsed from its RFC 9457 problem-detail body.
 * `fieldErrors` holds per-field validation messages (400); `field` names the clashing field (409).
 */
export class ApiError extends Error {
  readonly status: number;
  readonly fieldErrors: Record<string, string>;
  readonly field?: string;
  /** The full problem-detail body, for endpoint-specific fields. */
  readonly body: Record<string, unknown>;

  constructor(
    status: number,
    message: string,
    fieldErrors: Record<string, string> = {},
    field?: string,
    body: Record<string, unknown> = {},
  ) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.fieldErrors = fieldErrors;
    this.field = field;
    this.body = body;
  }

  /** A numeric field from the body, e.g. `attemptsRemaining`. */
  numberField(name: string): number | undefined {
    const value = this.body[name];
    return typeof value === 'number' ? value : undefined;
  }

  static async fromResponse(response: Response): Promise<ApiError> {
    let body: Record<string, unknown> & { detail?: unknown; errors?: unknown; field?: unknown } =
      {};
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
    return new ApiError(response.status, detail, fieldErrors, field, body);
  }
}

/** Thrown when the server can't be reached at all. */
export class NetworkError extends Error {
  constructor() {
    super('Could not reach the server. Check your connection and try again.');
    this.name = 'NetworkError';
  }
}
