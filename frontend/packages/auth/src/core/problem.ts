/** An error answer, as the screens read it. */
export interface Problem {
  status: number;
  message: string;
  /** Per-field messages (400 `errors`). */
  fieldErrors: Record<string, string>;
  /** The clashing field of a 409 (`field`). */
  field?: string;
  /** A number from the problem detail, such as `attemptsRemaining` or `retryAfterSeconds`. */
  number(name: string): number | undefined;
}

/**
 * Reads a thrown error as a problem detail: anything with a numeric `status`, and optionally the
 * body as `body` (RFC 9457: `detail`, `errors`, `field`, extra fields) or already split up as
 * `fieldErrors`/`field`. Anything else (no `status`, such as a network failure) is `null`.
 */
export function readProblem(error: unknown): Problem | null {
  if (!error || typeof error !== 'object') return null;
  const e = error as {
    status?: unknown;
    message?: unknown;
    body?: unknown;
    fieldErrors?: unknown;
    field?: unknown;
  };
  if (typeof e.status !== 'number') return null;
  const body = e.body && typeof e.body === 'object' ? (e.body as Record<string, unknown>) : {};
  const fieldErrors = asStrings(e.fieldErrors) ?? asStrings(body.errors) ?? {};
  const field =
    typeof e.field === 'string' ? e.field : typeof body.field === 'string' ? body.field : undefined;
  const message =
    typeof e.message === 'string' && e.message
      ? e.message
      : typeof body.detail === 'string'
        ? body.detail
        : `Request failed (${e.status})`;
  return {
    status: e.status,
    message,
    fieldErrors,
    field,
    number: (name) => (typeof body[name] === 'number' ? (body[name] as number) : undefined),
  };
}

function asStrings(value: unknown): Record<string, string> | undefined {
  if (!value || typeof value !== 'object') return undefined;
  return Object.fromEntries(Object.entries(value).map(([k, v]) => [k, String(v)]));
}

/** The message to show for an error that isn't a field's (network failures included). */
export function errorMessage(error: unknown): string {
  return error instanceof Error ? error.message : 'Something went wrong. Please try again.';
}
