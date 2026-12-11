import type {
  AdminActionResponse,
  AdminChipChangeResponse,
  AdminUserFilter,
  Role,
} from '../api/types';

// Words for the admin console. No React, so the mobile app can reuse it.

export const ROLE_NAMES: Record<Role, string> = {
  PLAYER: 'Player',
  ANALYTICS: 'Analytics',
  ADMIN: 'Admin',
};

export const ROLE_NOTES: Record<Role, string> = {
  PLAYER: 'Plays only. No staff tabs.',
  ANALYTICS: 'Sees the Analytics tab. Can’t change anything.',
  ADMIN: 'Sees Analytics and Admin: can change roles and chips, and lock or delete accounts.',
};

export const FILTERS: { id: AdminUserFilter; name: string }[] = [
  { id: 'all', name: 'All' },
  { id: 'staff', name: 'Staff' },
  { id: 'locked', name: 'Locked' },
];

/** The filter named in the URL (`?filter=staff`), else all. */
export function filterFromParam(value: string | null): AdminUserFilter {
  return FILTERS.find((f) => f.id === value)?.id ?? 'all';
}

const chips = new Intl.NumberFormat('en-US');

/** `+5,000`, `−30,000` (a real minus sign). */
export function signedChips(amount: number): string {
  return `${amount > 0 ? '+' : amount < 0 ? '−' : ''}${chips.format(Math.abs(amount))}`;
}

/** "Most chips one change can add or remove" isn't sent by the server, so keep it in step with app.admin. */
export const MAX_CHIP_ADJUSTMENT = 1_000_000;

/**
 * Checks the chip form: a whole number above zero, at most the limit, and not more than the
 * balance when removing. Returns the error, or null if it's fine.
 */
export function chipAmountError(text: string, remove: boolean, balance: number): string | null {
  const t = text.replace(/[,\s]/g, '');
  if (!/^\d+$/.test(t) || Number(t) === 0) return 'Enter a whole number of chips above zero';
  const n = Number(t);
  if (n > MAX_CHIP_ADJUSTMENT)
    return `At most ${chips.format(MAX_CHIP_ADJUSTMENT)} chips at a time`;
  if (remove && n > balance) return `Their balance is only ${chips.format(balance)}`;
  return null;
}

/** "adjusted chips +5,000", "changed role Player → Analytics", "locked", ... */
export function actionText(a: AdminActionResponse): string {
  switch (a.action) {
    case 'ROLE_CHANGE':
      return `changed the role of`;
    case 'CHIP_ADJUSTMENT':
      return `adjusted the chips of`;
    case 'LOCK':
      return 'locked';
    case 'UNLOCK':
      return 'unlocked';
    case 'DELETE':
      return 'deleted';
    case 'BOT_BRAIN':
      return 'changed the bot brain:';
    case 'BOT_ROLLBACK':
      return 'rolled back bot tuning:';
    case 'BOT_TUNING_PAUSE':
      return 'paused the nightly bot tuning';
    case 'BOT_TUNING_RESUME':
      return 'turned the nightly bot tuning back on';
    case 'BOT_TUNING_RUN':
      return 'started a bot tuning run';
    case 'DEPLOY':
      return 'asked for a deploy of';
    case 'DEPLOY_CANCEL':
      return 'cancelled the deploy of';
    case 'INVITE_ALLOW':
      return 'allowed a held invite bonus for';
    case 'INVITE_DENY':
      return 'denied a held invite bonus for';
    case 'INVITE_CODE_RESET':
      return 'reset the invite code of';
    case 'INVITE_CODE_UNPAUSE':
      return 'unpaused the invite code of';
  }
}

/**
 * What changed, after the name: "+5,000", "Player → Analytics", or for bot changes the server's
 * words ("Hard bots: Tuned → Rules"); empty for lock, unlock, delete.
 */
export function actionDetail(a: AdminActionResponse): string {
  if (a.detail) return a.detail;
  if (a.action === 'CHIP_ADJUSTMENT' && a.amount !== null) return signedChips(a.amount);
  if (a.action === 'ROLE_CHANGE' && a.fromRole && a.toRole) {
    return `${ROLE_NAMES[a.fromRole]} → ${ROLE_NAMES[a.toRole]}`;
  }
  return '';
}

/** Who did it: their name, or the command line for scripts/set-role.sh. */
export function actionBy(a: AdminActionResponse): string {
  return a.admin ?? 'Command line';
}

/** "Bought in · Main Street 1", "Admin adjustment", "Free top-up", ... */
export function chipChangeText(c: AdminChipChangeResponse): string {
  const at = c.tableName ? ` · ${c.tableName}` : '';
  switch (c.type) {
    case 'BUY_IN':
      return `Bought in${at}`;
    case 'CASH_OUT':
      return `Cashed out${at}`;
    case 'ADJUSTMENT':
      return 'Admin adjustment';
    case 'TOP_UP':
      return 'Free top-up';
    case 'INVITE_BONUS':
      return 'Invite bonus';
    case 'BONUS':
      return 'Sign-up bonus';
    case 'DEPOSIT':
      return `Deposit${at}`;
  }
}

const when = new Intl.DateTimeFormat('en-US', {
  month: 'short',
  day: 'numeric',
  hour: 'numeric',
  minute: '2-digit',
});

/** `Dec 5, 7:42 PM`, in the viewer's time zone. */
export function formatWhen(iso: string): string {
  return when.format(new Date(iso));
}
