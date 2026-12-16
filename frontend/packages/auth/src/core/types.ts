/** A signed-in answer: the access token, how long it lasts and your user (any shape). */
export interface SignedIn<U> {
  accessToken: string;
  /** Seconds the token lasts. */
  expiresIn: number;
  user: U;
}

/** A code was emailed (sign-up or password reset). Times are seconds from now. */
export interface CodeSent {
  /** The sign-up's or reset's id, for verify/confirm and resend. */
  id: string;
  /** The address, masked (`a•••@example.com`). */
  email: string;
  expiresInSeconds: number;
  resendInSeconds: number;
}

/** Step 1 of sign-up. Your extra fields (an invite code, a Terms tick) ride along. */
export interface SignUpInput {
  username: string;
  email: string;
  password: string;
  [extra: string]: unknown;
}
