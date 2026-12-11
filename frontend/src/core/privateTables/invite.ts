/**
 * Invite links for private tables: `/join/{code}`. Codes are 6 letters and digits without the
 * look-alikes (0/O, 1/I/L); people also type them by hand or paste a whole link, so input is
 * tidied before use.
 */

export const INVITE_CODE_LENGTH = 6;

/** The code in what someone typed or pasted: a code in any case, with spaces or dashes, or a link. */
export function normalizeInviteCode(input: string): string {
  const fromLink = /\/join\/([^/?#\s]+)/.exec(input);
  const raw = fromLink ? decodeURIComponent(fromLink[1]) : input;
  return raw.replace(/[\s-]/g, '').toUpperCase();
}

/** True if it looks like a whole code (the server has the final say). */
export function isInviteCode(code: string): boolean {
  return /^[A-Z0-9]{6}$/.test(code);
}

export function inviteLink(origin: string, code: string): string {
  return `${origin}/join/${encodeURIComponent(code)}`;
}

/** What Share and Copy send: one line a friend can tap. */
export function inviteMessage(tableName: string, link: string, code: string): string {
  return `Join my poker table "${tableName}" on Hold'em: ${link} (code ${code})`;
}

const PENDING_KEY = 'holdem.pendingInvite';

/**
 * Opened an invite link while signed out: remember the code (for this tab) so that after signing
 * in or registering, the lobby sends the player on to the invite.
 */
export function savePendingInvite(code: string): void {
  try {
    sessionStorage.setItem(PENDING_KEY, code);
  } catch {
    // Storage unavailable: they land in the lobby and can type the code there.
  }
}

/** The remembered invite code, without forgetting it (the sign-up form sends it along). */
export function peekPendingInvite(): string | null {
  try {
    return sessionStorage.getItem(PENDING_KEY);
  } catch {
    return null;
  }
}

/** Returns the remembered invite code once, then forgets it. */
export function takePendingInvite(): string | null {
  try {
    const code = sessionStorage.getItem(PENDING_KEY);
    sessionStorage.removeItem(PENDING_KEY);
    return code;
  } catch {
    return null;
  }
}

/** True if an invite is waiting for the player to sign in (without forgetting it). */
export function hasPendingInvite(): boolean {
  try {
    return sessionStorage.getItem(PENDING_KEY) !== null;
  } catch {
    return false;
  }
}
