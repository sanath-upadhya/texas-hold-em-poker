// Words for Admin › Invites and the player page's Invites section. No React.

const chips = new Intl.NumberFormat('en-US');

/** Why a bonus was held, for admins. */
export function heldReasonText(reason: string | null | undefined): string {
  switch (reason) {
    case 'SAME_IP':
      return 'Signed up from the address the inviter last logged in from';
    case 'MANY_FROM_IP':
      return 'One of several invite sign-ups from the same address in a day';
    default:
      return 'Held for a check';
  }
}

/** Why a bonus wasn't paid, for admins. */
function notPaidText(reason: string | null | undefined): string {
  switch (reason) {
    case 'SELF':
      return 'Not paid: same email as the inviter';
    case 'CAP':
      return 'Not paid: monthly limit reached';
    case 'DENIED':
      return 'Not paid: denied by an admin';
    case 'INVITER_GONE':
      return 'Not paid: inviter deleted or locked';
    case 'PLAYER_GONE':
      return 'Not paid: player deleted or locked';
    case 'BONUS_OFF':
      return 'Not paid: bonuses were off';
    default:
      return 'Not paid';
  }
}

/** Where one invite's bonus stands: "Paid +2,000", "3 of 5 hands", "Held: …", "Not paid: …". */
export function inviteStateText(
  state: string,
  reason: string | null | undefined,
  hands: number,
  handsNeeded: number,
  bonusChips?: number | null,
): string {
  switch (state) {
    case 'PAID':
      return `Paid +${chips.format(bonusChips ?? 0)}`;
    case 'WAITING':
      return `Waiting: ${hands} of ${handsNeeded} hands`;
    case 'HELD':
      return `Held: ${heldReasonText(reason).toLowerCase()}`;
    case 'EXPIRED':
      return 'Expired: not enough hands in time';
    case 'NOT_PAID':
      return notPaidText(reason);
    default:
      return state;
  }
}

/** What happened when an admin allowed a held bonus (the invite's new state). */
export function allowedText(state: string, inviter: string, player: string): string {
  switch (state) {
    case 'PAID':
      return `Paid ${inviter} the bonus for inviting ${player}.`;
    case 'WAITING':
      return `Allowed. ${inviter} is paid once ${player} has played the hands.`;
    case 'EXPIRED':
      return `Allowed, but it had expired: ${player} didn't play the hands in time.`;
    default:
      return `Allowed, but it wasn't paid (the monthly limit, or an account is gone).`;
  }
}

/** The bonus of the invite that brought a player, after "Bonus: ". */
export function invitedByBonusText(state: string, reason: string | null | undefined): string {
  switch (state) {
    case 'PAID':
      return 'paid to the inviter';
    case 'WAITING':
      return 'waiting for their hands';
    case 'HELD':
      return 'held for a check';
    case 'EXPIRED':
      return 'expired';
    case 'NOT_PAID':
      return notPaidText(reason)
        .replace(/^Not paid: (.*)$/, 'not paid ($1)')
        .replace(/^Not paid$/, 'not paid');
    default:
      return state;
  }
}
