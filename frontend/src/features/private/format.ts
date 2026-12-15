import type { PrivateTableInviteResponse, PrivateTableResponse } from '../../core/api/types';
import { formatChips } from '@sanath-upadhya/ui';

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

/** "just now", "5 min ago", "3 h ago" or "2 days ago". */
export function sentAgo(sentAt: string, now: number = Date.now()): string {
  const minutes = Math.max(0, Math.floor((now - Date.parse(sentAt)) / 60_000));
  if (minutes < 1) return 'just now';
  if (minutes < 60) return `${minutes} min ago`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours} h ago`;
  const days = Math.floor(hours / 24);
  return days === 1 ? '1 day ago' : `${days} days ago`;
}
