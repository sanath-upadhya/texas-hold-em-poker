import type { InvitesResponse, JoinedPlayerResponse } from '../api/types';

/**
 * Personal invite links: `/invite/{code}`. A signed-out visitor's code is remembered in this
 * browser for a week, so it still counts if they close the tab and sign up later (or open the
 * emailed sign-up code in another tab).
 */

export const PERSONAL_CODE_LENGTH = 8;
const PENDING_KEY = 'holdem.pendingPersonalInvite';
const REMEMBER_FOR_MS = 7 * 24 * 60 * 60 * 1000;

export function personalInviteLink(origin: string, code: string): string {
  return `${origin}/invite/${encodeURIComponent(code)}`;
}

/** What Share and Copy send: one line a friend can tap. */
export function personalInviteMessage(link: string, code: string): string {
  return `Come play poker with me on Hold'em: ${link} (invite code ${code})`;
}

/** The code in what someone typed or pasted: any case, spaces or dashes, or a whole link. */
export function normalizePersonalCode(input: string): string {
  const fromLink = /\/invite\/([^/?#\s]+)/.exec(input);
  const raw = fromLink ? decodeURIComponent(fromLink[1]) : input;
  return raw.replace(/[\s-]/g, '').toUpperCase();
}

/** Remembers the invite code of a link opened while signed out. */
export function savePendingPersonalInvite(code: string, now = Date.now()): void {
  try {
    localStorage.setItem(PENDING_KEY, JSON.stringify({ code, savedAt: now }));
  } catch {
    // Storage unavailable: they can still type the code on the sign-up form.
  }
}

/** The remembered invite code, if it's under a week old (without forgetting it). */
export function pendingPersonalInvite(now = Date.now()): string | null {
  try {
    const raw = localStorage.getItem(PENDING_KEY);
    if (!raw) return null;
    const saved = JSON.parse(raw) as { code?: unknown; savedAt?: unknown };
    if (typeof saved.code !== 'string' || typeof saved.savedAt !== 'number') return null;
    if (now - saved.savedAt > REMEMBER_FOR_MS) {
      localStorage.removeItem(PENDING_KEY);
      return null;
    }
    return saved.code;
  } catch {
    return null;
  }
}

export function clearPendingPersonalInvite(): void {
  try {
    localStorage.removeItem(PENDING_KEY);
  } catch {
    // Nothing to clear.
  }
}

const chips = new Intl.NumberFormat('en-US');

/** Where a player's invite bonus stands, for the profile's list (null = nothing to say). */
export function bonusText(j: JoinedPlayerResponse, rules: InvitesResponse): string | null {
  switch (j.bonus) {
    case 'PAID':
      return `+${chips.format(j.bonusChips ?? 0)} chips`;
    case 'WAITING':
      return rules.bonusChips > 0 ? `${j.handsPlayed} of ${rules.handsNeeded} hands` : null;
    case 'HELD':
      return 'Bonus being checked';
    case 'EXPIRED':
      return 'No bonus: not enough hands in time';
    case 'NOT_PAID':
      if (j.reason === 'BONUS_OFF') return null;
      if (j.reason === 'CAP') return 'No bonus: monthly limit reached';
      return 'No bonus';
    default:
      return null;
  }
}
