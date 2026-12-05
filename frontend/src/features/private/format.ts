import type { PrivateTableInviteResponse, PrivateTableResponse } from '../../core/api/types';
import { formatChips } from '../../ui/format';

type TableFacts = Pick<
  PrivateTableResponse | PrivateTableInviteResponse,
  'smallBlind' | 'bigBlind' | 'ante' | 'speedName' | 'actionSeconds'
>;

/** "Blinds 5/10 · Normal 30 s", or "Relaxed, no clock". */
export function blindsAndClock(t: TableFacts): string {
  const ante = t.ante > 0 ? ` · ante ${formatChips(t.ante)}` : '';
  const clock =
    t.actionSeconds === 0 ? `${t.speedName}, no clock` : `${t.speedName} ${t.actionSeconds} s`;
  return `Blinds ${formatChips(t.smallBlind)}/${formatChips(t.bigBlind)}${ante} · ${clock}`;
}
