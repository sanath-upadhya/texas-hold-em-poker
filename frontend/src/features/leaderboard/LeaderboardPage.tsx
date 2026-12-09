import { useQuery } from '@tanstack/react-query';
import { Link, useSearchParams } from 'react-router';
import { useAuth, useServices } from '../../app/services';
import type { LeaderboardEntryResponse, LeaderboardPeriod } from '../../core/api/types';
import { signedChips } from '../../core/history/handHistory';
import {
  PERIODS,
  periodFromParam,
  periodPhrase,
  resetText,
} from '../../core/leaderboard/leaderboard';
import { Alert } from '../../ui/Alert';
import { Avatar } from '../../ui/Avatar';
import { formatChips } from '../../ui/format';
import { resultColor } from '../history/resultColor';

type Entry = LeaderboardEntryResponse;

/** Ring and badge colour for places 1 to 3. */
const MEDAL = ['bg-accent', 'bg-medal-silver', 'bg-medal-bronze'];
const PODIUM_COLUMN = ['col-start-2', 'col-start-1', 'col-start-3'];

function PlayerAvatar({ e, className }: { e: Entry; className: string }) {
  return (
    <Avatar
      avatar={e.deleted ? null : e.avatar}
      username={e.deleted ? '?' : e.name}
      className={className}
    />
  );
}

function YouTag() {
  return (
    <span className="ml-2 shrink-0 rounded-md bg-accent px-1.5 py-0.5 align-middle text-[11px] font-bold not-italic text-on-accent">
      YOU
    </span>
  );
}

function Podium({ top }: { top: Entry[] }) {
  // Read 1st, 2nd, 3rd, but shown 2nd, 1st, 3rd so the winner stands in the middle.
  return (
    <ol
      aria-label="Top three"
      data-tour="leaderboard-ranks"
      className="grid grid-cols-3 items-end gap-2 md:gap-3"
    >
      {top.map((e) => (
        <li
          key={e.rank}
          className={`flex min-w-0 flex-col items-center gap-1.5 rounded-2xl border bg-surface px-2 text-center md:px-4 ${
            e.rank === 1 ? 'border-accent pb-4 pt-5 md:pt-6' : 'border-border pb-3 pt-4'
          } row-start-1 ${PODIUM_COLUMN[e.rank - 1]}`}
        >
          <div className="relative">
            <span className={`block rounded-full p-[3px] ${MEDAL[e.rank - 1]}`}>
              <PlayerAvatar
                e={e}
                className={e.rank === 1 ? 'size-14 md:size-16' : 'size-11 md:size-14'}
              />
            </span>
            <span
              className={`absolute -bottom-1.5 left-1/2 grid size-6 -translate-x-1/2 place-items-center rounded-full text-[12px] font-extrabold text-on-accent ${MEDAL[e.rank - 1]}`}
              aria-hidden="true"
            >
              {e.rank}
            </span>
          </div>
          <span className="sr-only">Rank {e.rank}</span>
          <p
            className={`mt-1 w-full truncate text-[14px] font-semibold md:text-[15px] ${
              e.deleted ? 'italic text-muted' : ''
            }`}
          >
            {e.name}
          </p>
          {e.you && <YouTag />}
          <p className={`text-[15px] font-bold md:text-lg ${resultColor(e.netChips)}`}>
            {signedChips(e.netChips)}
          </p>
          <p className="text-[12px] text-muted md:text-[13px]">
            {formatChips(e.handsPlayed)} hands
          </p>
        </li>
      ))}
    </ol>
  );
}

function Row({ e }: { e: Entry }) {
  return (
    <li
      className={`flex min-h-14 items-center gap-3 rounded-xl border px-3 md:gap-4 md:px-4 ${
        e.you ? 'border-accent bg-surface-2' : 'border-border bg-surface'
      }`}
    >
      <span className="w-8 shrink-0 text-right text-[15px] font-bold tabular-nums text-text-2">
        <span className="sr-only">Rank </span>
        {e.rank}
      </span>
      <PlayerAvatar e={e} className="size-8" />
      <div className="flex min-w-0 flex-1 flex-col">
        <p className="flex min-w-0 items-center text-[15px] font-semibold">
          <span className={`truncate ${e.deleted ? 'italic text-muted' : ''}`}>{e.name}</span>
          {e.you && <YouTag />}
        </p>
        <p className="truncate text-[13px] text-muted md:hidden">
          {formatChips(e.handsPlayed)} hands
        </p>
      </div>
      <span className="hidden w-24 shrink-0 text-right text-[14px] tabular-nums text-text-2 md:block">
        <span className="sr-only">Hands played </span>
        {formatChips(e.handsPlayed)}
      </span>
      <span className="hidden w-24 shrink-0 text-right text-[14px] tabular-nums text-text-2 md:block">
        <span className="sr-only">Hands won </span>
        {formatChips(e.handsWon)}
      </span>
      <span
        className={`w-[5.5rem] shrink-0 text-right text-[15px] font-bold tabular-nums md:w-28 ${resultColor(e.netChips)}`}
      >
        <span className="sr-only">Net chips </span>
        {signedChips(e.netChips)}
      </span>
    </li>
  );
}

function YourSpot({ you, period }: { you: Entry | null; period: LeaderboardPeriod }) {
  const { api } = useServices();
  const cachedUser = useAuth((s) => s.user);
  const me = useQuery({ queryKey: ['me'], queryFn: api.me });
  const user = me.data ?? cachedUser;
  const phrase = periodPhrase(period);
  return (
    <section
      aria-label="Your spot"
      data-tour="leaderboard-you"
      className="flex items-center gap-3 rounded-2xl border border-accent/60 bg-surface p-3 md:p-4"
    >
      <Avatar avatar={user?.avatar} username={user?.username} className="size-10" />
      <div className="flex min-w-0 flex-1 flex-col">
        <p className="text-[12px] font-semibold uppercase tracking-[.06em] text-muted">Your spot</p>
        {you ? (
          <p className="text-[15px] font-semibold">
            #{formatChips(you.rank)} {phrase}
            <span className="font-normal text-text-2"> · {formatChips(you.handsPlayed)} hands</span>
          </p>
        ) : (
          <p className="text-[15px] text-text-2">
            Not ranked {phrase} yet. Play a hand to get on the board.
          </p>
        )}
      </div>
      {you && (
        <span className={`shrink-0 text-lg font-bold ${resultColor(you.netChips)}`}>
          <span className="sr-only">Net chips </span>
          {signedChips(you.netChips)}
        </span>
      )}
    </section>
  );
}

/** The Leaderboard tab: players ranked by chips won at the public tables, by period. */
export function LeaderboardPage() {
  const { api } = useServices();
  const [params, setParams] = useSearchParams();
  const period = periodFromParam(params.get('period'));
  const board = useQuery({
    queryKey: ['leaderboard', period],
    queryFn: () => api.leaderboard(period),
    // The server works the board out at most once a minute.
    refetchInterval: 60_000,
  });
  const entries = board.data?.entries ?? [];
  const you = board.data?.you ?? null;
  const youInList = entries.some((e) => e.you);

  return (
    <main className="mx-auto flex w-full max-w-[880px] flex-1 flex-col gap-5 px-4 py-6 md:py-8">
      <div className="flex flex-col gap-1">
        <h1 className="text-2xl font-bold">Leaderboard</h1>
        <p className="text-[14px] text-muted">
          Players ranked by chips won at the public tables. Practice hands don&apos;t count.
        </p>
      </div>

      <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
        <div
          role="radiogroup"
          aria-label="Period"
          data-tour="leaderboard-period"
          className="flex rounded-xl border border-border bg-surface p-1"
        >
          {PERIODS.map((p) => (
            <button
              key={p.id}
              type="button"
              role="radio"
              aria-checked={p.id === period}
              onClick={() => setParams({ period: p.id.toLowerCase() }, { replace: true })}
              className={`min-h-11 flex-1 whitespace-nowrap rounded-lg px-2 text-[15px] font-semibold sm:flex-none sm:px-4 ${
                p.id === period ? 'bg-accent text-on-accent' : 'text-text-2 hover:text-text'
              }`}
            >
              {p.label}
            </button>
          ))}
        </div>
        {board.data && <p className="text-[13px] text-muted">{resetText(board.data.endsAt)}</p>}
      </div>

      {board.isError && <Alert tone="error">{board.error.message}</Alert>}
      {board.isPending && <p className="text-muted">Loading the leaderboard…</p>}

      {board.isSuccess && (
        <>
          <YourSpot you={you} period={period} />
          {entries.length === 0 ? (
            <div
              data-tour="leaderboard-ranks"
              className="flex flex-col items-start gap-3 rounded-2xl border border-border bg-surface p-5"
            >
              <p className="text-text-2">
                No hands played {periodPhrase(period)} yet. Be the first on the board.
              </p>
              <Link
                to="/lobby"
                className="inline-flex min-h-11 items-center rounded-[10px] bg-accent px-5 text-[15px] font-bold text-on-accent hover:bg-accent-hover"
              >
                Go to the lobby
              </Link>
            </div>
          ) : (
            <>
              <Podium top={entries.slice(0, 3)} />
              {entries.length > 3 && (
                <section aria-label="Rankings" className="flex flex-col gap-2">
                  <div
                    aria-hidden="true"
                    className="hidden items-center gap-4 px-4 text-[12px] font-semibold uppercase tracking-[.06em] text-muted md:flex"
                  >
                    <span className="w-8 text-right">#</span>
                    <span className="flex-1 pl-12">Player</span>
                    <span className="w-24 text-right">Hands</span>
                    <span className="w-24 text-right">Won</span>
                    <span className="w-28 text-right">Net chips</span>
                  </div>
                  <ol className="flex flex-col gap-2">
                    {entries.slice(3).map((e) => (
                      <Row key={e.rank} e={e} />
                    ))}
                  </ol>
                </section>
              )}
              {!youInList && you && (
                <section aria-label="Your rank" className="flex flex-col gap-2">
                  <p aria-hidden="true" className="text-center text-muted">
                    ⋮
                  </p>
                  <ol>
                    <Row e={you} />
                  </ol>
                </section>
              )}
            </>
          )}
        </>
      )}
    </main>
  );
}
