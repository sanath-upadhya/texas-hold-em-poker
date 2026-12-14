import { useQuery } from '@tanstack/react-query';
import { Link, useParams } from 'react-router';
import { useServices } from '../../app/services';
import type { HandDetailResponse, HandPlayerResponse } from '../../core/api/types';
import {
  actionText,
  atShowdown,
  playerStatus,
  resultLines,
  signedChips,
  STREET_NAME,
  streets,
} from '../../core/history/handHistory';
import { Alert } from '../../ui/Alert';
import { Avatar } from '../../ui/Avatar';
import { formatChips } from '../../ui/format';
import { PlayingCard } from '../../ui/PlayingCard';
import { PrivateBadge } from '../private/parts';
import { resultColor } from './resultColor';

const when = new Intl.DateTimeFormat('en-US', { dateStyle: 'medium', timeStyle: 'short' });

const sectionHeading = 'text-[13px] font-semibold uppercase tracking-[.06em] text-muted';

function PlayerAvatar({ player, size }: { player: HandPlayerResponse; size: string }) {
  if (player.deleted) {
    return (
      <span
        className={`grid shrink-0 place-items-center rounded-full bg-[#2b3a4a] text-muted ${size}`}
        aria-hidden="true"
      >
        <svg viewBox="0 0 24 24" className="size-[55%]" fill="currentColor">
          <circle cx="12" cy="8" r="4" />
          <path d="M4 21c0-4.4 3.6-7 8-7s8 2.6 8 7z" />
        </svg>
      </span>
    );
  }
  return <Avatar avatar={player.avatar} username={player.name} className={size} />;
}

function Name({ player }: { player: HandPlayerResponse }) {
  return (
    <span className={`font-semibold ${player.deleted ? 'italic text-muted' : ''}`}>
      {player.name}
    </span>
  );
}

function Cards({ player }: { player: HandPlayerResponse }) {
  if (player.cards && player.cards.length > 0) {
    return (
      <div className="flex shrink-0 gap-1" aria-label={`${player.name}'s cards`} role="group">
        {player.cards.map((c) => (
          <PlayingCard key={c} code={c} size="xs" />
        ))}
      </div>
    );
  }
  return (
    <div className="flex shrink-0 gap-1 opacity-50" role="group" aria-label="Cards not shown">
      <PlayingCard faceDown size="xs" />
      <PlayingCard faceDown size="xs" />
    </div>
  );
}

function Players({ hand }: { hand: HandDetailResponse }) {
  return (
    <section aria-labelledby="hand-players" className="flex flex-col gap-2">
      <h2 id="hand-players" className={sectionHeading}>
        Players
      </h2>
      <ul className="flex flex-col divide-y divide-border rounded-2xl border border-border bg-surface">
        {hand.players.map((p) => (
          <li key={p.seat} className="flex items-center gap-3 px-3 py-2.5 md:px-4">
            <PlayerAvatar player={p} size="size-9" />
            <div className="flex min-w-0 flex-1 flex-col">
              <div className="flex min-w-0 items-center gap-1.5">
                <span className="truncate text-[15px]">
                  <Name player={p} />
                </span>
                {p.you && (
                  <span className="rounded-full bg-accent/15 px-1.5 py-0.5 text-[11px] font-bold uppercase text-accent">
                    You
                  </span>
                )}
                <span
                  className="rounded-full border border-border px-1.5 py-0.5 text-[11px] font-bold text-text-2"
                  title="Position"
                >
                  {p.position}
                </span>
              </div>
              <span className="truncate text-[13px] text-muted">
                {playerStatus(p)}
                <span className="hidden sm:inline">
                  {' '}
                  · started with {formatChips(p.startingStack)}
                </span>
              </span>
            </div>
            <Cards player={p} />
            <span className={`w-16 shrink-0 text-right font-bold ${resultColor(p.netResult)}`}>
              {signedChips(p.netResult)}
            </span>
          </li>
        ))}
      </ul>
    </section>
  );
}

function Line({ player, text }: { player: HandPlayerResponse | undefined; text: string }) {
  return (
    <li className="flex items-center gap-2.5 py-1.5 text-[14px]">
      {player && <PlayerAvatar player={player} size="size-6" />}
      <span className="min-w-0">
        {player && <Name player={player} />} <span className="text-text-2">{text}</span>
      </span>
    </li>
  );
}

function Action({ hand }: { hand: HandDetailResponse }) {
  const bySeat = new Map(hand.players.map((p) => [p.seat, p]));
  const showdown = atShowdown(hand);
  return (
    <section aria-labelledby="hand-action" className="flex flex-col gap-2">
      <h2 id="hand-action" className={sectionHeading}>
        Action
      </h2>
      <ol className="flex flex-col gap-3">
        {streets(hand).map((s) => (
          <li key={s.street} className="rounded-2xl border border-border bg-surface p-3 md:p-4">
            <div className="mb-1 flex items-center gap-2">
              <h3 className="text-[15px] font-bold">{STREET_NAME[s.street]}</h3>
              {s.cards.length > 0 && (
                <div
                  className="flex gap-1"
                  role="group"
                  aria-label={`${STREET_NAME[s.street]} cards`}
                >
                  {s.cards.map((c) => (
                    <PlayingCard key={c} code={c} size="xs" />
                  ))}
                </div>
              )}
              {s.potBefore > 0 && (
                <span className="ml-auto text-[13px] text-muted">
                  pot {formatChips(s.potBefore)}
                </span>
              )}
            </div>
            {s.actions.length > 0 ? (
              <ul>
                {s.actions.map((a, i) => (
                  <Line key={i} player={bySeat.get(a.seat)} text={actionText(a)} />
                ))}
              </ul>
            ) : (
              <p className="py-1.5 text-[14px] text-muted">No betting: everyone was all in.</p>
            )}
          </li>
        ))}
        <li className="rounded-2xl border border-accent/40 bg-accent/5 p-3 md:p-4">
          <div className="mb-1 flex items-center gap-2">
            <h3 className="text-[15px] font-bold">{showdown ? 'Showdown' : 'Result'}</h3>
            <span className="ml-auto text-[13px] text-muted">pot {formatChips(hand.pot)}</span>
          </div>
          <ul>
            {resultLines(hand).map((l, i) => (
              <Line key={i} player={bySeat.get(l.seat)} text={l.text} />
            ))}
          </ul>
        </li>
      </ol>
    </section>
  );
}

function StepLink({ id, dir }: { id: number | null; dir: 'older' | 'newer' }) {
  const label = dir === 'older' ? 'Older' : 'Newer';
  const cls =
    'inline-flex min-h-11 items-center gap-1 rounded-[10px] border border-border px-3 text-[14px] font-semibold';
  const icon = (
    <svg
      viewBox="0 0 24 24"
      className="size-4"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      aria-hidden="true"
    >
      <path d={dir === 'older' ? 'M15 6l-6 6 6 6' : 'M9 6l6 6-6 6'} />
    </svg>
  );
  const content = (
    <>
      {dir === 'older' && icon}
      {label}
      {dir === 'newer' && icon}
    </>
  );
  if (id === null) {
    return (
      <span className={`${cls} text-muted opacity-50`} aria-disabled="true">
        {content}
      </span>
    );
  }
  return (
    <Link
      to={`/history/hands/${id}`}
      aria-label={`${label} hand`}
      className={`${cls} text-text-2 hover:bg-surface`}
    >
      {content}
    </Link>
  );
}

function YourResult({ hand }: { hand: HandDetailResponse }) {
  const you = hand.players.find((p) => p.you);
  if (!you) return null;
  const net = you.netResult;
  return (
    <p className="text-[15px]">
      {net > 0 ? 'You won ' : net < 0 ? 'You lost ' : 'You broke even'}
      {net !== 0 && (
        <span className={`font-bold ${resultColor(net)}`}>{formatChips(Math.abs(net))}</span>
      )}
      {you.handName && you.outcome !== 'FOLDED' && (
        <span className="text-text-2"> · {you.handName}</span>
      )}
    </p>
  );
}

function HandView({ hand }: { hand: HandDetailResponse }) {
  const ante = hand.ante > 0 ? ` · ante ${formatChips(hand.ante)}` : '';
  return (
    <>
      <div className="flex flex-col gap-4 rounded-2xl border border-border bg-surface-2 p-4 md:flex-row md:items-center md:p-5">
        <div className="flex min-w-0 flex-1 flex-col gap-1">
          <div className="flex items-center gap-2">
            <h1 className="text-xl font-bold md:text-2xl">
              {hand.practice
                ? 'Practice hand'
                : `${hand.tableName} · Hand #${formatChips(hand.handNumber)}`}
            </h1>
            {hand.privateTable && <PrivateBadge />}
            {hand.practice && (
              <span className="inline-flex shrink-0 items-center rounded-full border border-accent/60 bg-accent/10 px-2 py-0.5 text-[11px] font-bold uppercase tracking-[.08em] text-accent">
                Against bots
              </span>
            )}
          </div>
          <p className="text-[14px] text-muted">
            Blinds {formatChips(hand.smallBlind)}/{formatChips(hand.bigBlind)}
            {ante}
            {hand.speed && ` · ${hand.speed}`} · {when.format(new Date(hand.endedAt))}
          </p>
          <YourResult hand={hand} />
        </div>
        {hand.board.length > 0 && (
          <div className="flex flex-col items-center gap-2 rounded-xl border-2 border-felt-rail bg-[radial-gradient(ellipse_at_50%_40%,var(--color-felt-light),var(--color-felt-dark))] p-3">
            <div className="flex gap-1.5" role="group" aria-label="Board">
              {hand.board.map((c) => (
                <PlayingCard key={c} code={c} size="sm" />
              ))}
            </div>
            <span className="text-[13px] font-semibold text-white/90">
              Final pot {formatChips(hand.pot)}
            </span>
          </div>
        )}
      </div>

      <div className="grid grid-cols-[minmax(0,1fr)] gap-5 md:grid-cols-[minmax(0,1fr)_minmax(0,1fr)]">
        <Players hand={hand} />
        <Action hand={hand} />
      </div>
    </>
  );
}

/**
 * One past hand, street by street. At `/history/hands/:handId`, or `/history/latest` for your
 * most recent hand (the table's "Last hand" button).
 */
export function HandPage() {
  const { api } = useServices();
  const { handId } = useParams();
  const latest = useQuery({
    queryKey: ['hands', 'latest'],
    queryFn: () => api.hands(undefined, 1),
    enabled: handId === undefined,
  });
  const id = handId === undefined ? latest.data?.hands[0]?.id : Number(handId);
  const hand = useQuery({
    queryKey: ['hand', id],
    queryFn: () => api.hand(id!),
    enabled: id !== undefined && Number.isFinite(id),
  });
  const noHands = handId === undefined && latest.isSuccess && latest.data.hands.length === 0;
  const error = latest.error ?? hand.error;

  return (
    <main className="mx-auto flex w-full max-w-[1040px] flex-1 flex-col gap-5 px-4 py-5 md:py-7">
      <div className="flex items-center justify-between gap-2">
        <Link
          to={id !== undefined && id < 0 ? '/history?source=practice' : '/history'}
          className="inline-flex min-h-11 items-center gap-1 text-[14px] font-semibold text-text-2 hover:text-text"
        >
          <svg
            viewBox="0 0 24 24"
            className="size-5"
            fill="none"
            stroke="currentColor"
            strokeWidth="2"
            aria-hidden="true"
          >
            <path d="M15 6l-6 6 6 6" />
          </svg>
          Hand history
        </Link>
        {hand.data && (
          <nav aria-label="Your other hands" className="flex gap-2">
            <StepLink id={hand.data.olderId} dir="older" />
            <StepLink id={hand.data.newerId} dir="newer" />
          </nav>
        )}
      </div>

      {error && <Alert tone="error">{error.message}</Alert>}
      {noHands && <p className="text-text-2">You haven&apos;t played any hands yet.</p>}
      {hand.data ? (
        <HandView hand={hand.data} />
      ) : (
        !error && !noHands && <p className="text-muted">Loading the hand…</p>
      )}
    </main>
  );
}
