import type { SeatResponse } from '../../core/api/types';
import { Avatar } from '../../ui/Avatar';
import { formatChips } from '@sanath-upadhya/ui';
import { PlayingCard } from '@sanath-upadhya/playing-cards';

export interface SeatPodProps {
  seat: SeatResponse;
  isYou: boolean;
  isButton: boolean;
  toAct: boolean;
  /** 0..1 of the action clock left, when this seat is to act and a clock runs. */
  clockFraction: number | null;
  inTimeBank: boolean;
  lastAction?: string;
  /** Cards shown at the end of the last hand. */
  shownCards?: string[];
  /** Chips won in the last hand. */
  won?: number;
  /** Threw away a losing hand at showdown in the last hand, unseen. */
  mucked?: boolean;
  handRunning: boolean;
  /** A practice bot: gets a small BOT tag. */
  bot?: boolean;
}

/** One player around the table: cards, avatar, name, stack and what they last did. */
export function SeatPod({
  seat,
  isYou,
  isButton,
  toAct,
  clockFraction,
  inTimeBank,
  lastAction,
  shownCards,
  won,
  mucked,
  handRunning,
  bot = false,
}: SeatPodProps) {
  const folded = seat.status === 'FOLDED';
  const inHand = handRunning && (seat.status === 'ACTIVE' || seat.status === 'ALL_IN');
  const status = seat.sittingOut
    ? 'Sitting out'
    : seat.status === 'ALL_IN'
      ? 'All-in'
      : folded
        ? 'Folded'
        : mucked && !handRunning
          ? 'Mucked'
          : lastAction;

  const label = [
    isYou ? `${seat.name} (you)` : bot ? `${seat.name} (bot)` : seat.name,
    `${formatChips(seat.stack)} chips`,
    isButton ? 'dealer' : null,
    toAct ? 'to act' : null,
    status,
    won ? `won ${formatChips(won)}` : null,
  ]
    .filter(Boolean)
    .join(', ');

  return (
    <div
      role="group"
      aria-label={label}
      className={`flex w-[84px] flex-col items-center gap-1 md:w-[104px] ${
        folded || seat.sittingOut ? 'opacity-50' : ''
      }`}
    >
      <div className="flex h-[34px] items-end gap-0.5 md:h-[42px]" aria-hidden="true">
        {shownCards && shownCards.length > 0 && !isYou
          ? shownCards.map((c) => <MiniCard key={c} code={c} />)
          : inHand &&
            !isYou && (
              <>
                <MiniCard />
                <MiniCard />
              </>
            )}
      </div>
      <div
        className={`relative flex w-full flex-col items-center rounded-xl border bg-surface px-1.5 pb-1.5 pt-1 shadow-lg ${
          toAct
            ? 'border-accent ring-2 ring-accent/60'
            : isYou
              ? 'border-accent/70'
              : 'border-border'
        }`}
      >
        <div className="flex w-full items-center gap-1.5">
          <Avatar
            avatar={seat.avatar}
            username={seat.name}
            className="size-6 text-[10px] md:size-7"
          />
          <span className="min-w-0 flex-1 truncate text-left text-xs font-semibold md:text-[13px]">
            {isYou ? 'You' : seat.name}
          </span>
        </div>
        <span className="text-xs font-semibold text-text-2 md:text-[13px]">
          {formatChips(seat.stack)}
        </span>
        <span
          className={`h-4 truncate text-[11px] leading-4 ${won ? 'font-bold text-accent' : 'text-muted'}`}
        >
          {won ? `Wins ${formatChips(won)}` : (status ?? '')}
        </span>
        {clockFraction !== null && (
          <div className="absolute inset-x-1.5 bottom-0.5 h-1 overflow-hidden rounded-full bg-black/40">
            <div
              className={`h-full rounded-full ${inTimeBank ? 'bg-danger' : 'bg-accent'}`}
              style={{ width: `${Math.round(clockFraction * 100)}%` }}
            />
          </div>
        )}
        {bot && (
          <span
            className="absolute -left-2 -top-2 rounded-full border border-border bg-surface-2 px-1.5 text-[9px] font-extrabold uppercase leading-4 tracking-wider text-text-2 shadow"
            aria-hidden="true"
          >
            Bot
          </span>
        )}
        {isButton && (
          <span
            className="absolute -right-2 -top-2 grid size-5 place-items-center rounded-full bg-white text-[10px] font-extrabold text-suit-black shadow"
            aria-hidden="true"
          >
            D
          </span>
        )}
      </div>
    </div>
  );
}

/** A small card for the seats: face up when there's a code, else a card back. */
function MiniCard({ code }: { code?: string }) {
  return <PlayingCard code={code} size="xs" />;
}
