/**
 * A one-time message for the sign-in page after the app signed the user out on purpose (e.g. the
 * account was deleted). Kept in sessionStorage because signing out redirects to /login on its
 * own, which drops any router state.
 */
const KEY = 'holdem.signOutNotice';

export type SignOutNotice = 'accountDeleted';

export function setSignOutNotice(notice: SignOutNotice): void {
  try {
    sessionStorage.setItem(KEY, notice);
  } catch {
    // Storage unavailable: no notice, nothing else breaks.
  }
}

/** Returns the notice once, then forgets it. */
export function takeSignOutNotice(): SignOutNotice | null {
  try {
    const value = sessionStorage.getItem(KEY);
    sessionStorage.removeItem(KEY);
    return value === 'accountDeleted' ? value : null;
  } catch {
    return null;
  }
}
