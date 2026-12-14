import { useInfiniteQuery, useQuery } from '@tanstack/react-query';
import { Link, useSearchParams } from 'react-router';
import { useServices } from '../../app/services';
import type { HandSource, HandSummaryResponse } from '../../core/api/types';
import { groupByDay, signedChips, summaryText } from '../../core/history/handHistory';
import { Alert } from '../../ui/Alert';
import { formatChips } from '../../ui/format';
import { PlayingCard } from '../../ui/PlayingCard';
import { useNow } from '../../ui/useNow';
import { resultColor } from './resultColor';

const time = new Intl.DateTimeFormat('en-US', { hour: 'numeric', minute: '2-digit' });

function Stat({ label, value, tone = '' }: { label: string; value: string; tone?: string }) {
  return (
    <div className="flex min-w-0 flex-1 flex-col gap-0.5 rounded-2xl border border-border bg-surface p-3 md:p-4">
      <dt className="text-[12px] font-semibold uppercase tracking-[.06em] text-muted">{label}</dt>
      <dd className={`text-lg font-bold md:text-xl ${tone}`}>{value}</dd>
    </div>
  );
}

function Stats() {
  const { api } = useServices();
  const stats = useQuery({ queryKey: ['hand-stats'], queryFn: api.handStats });
  if (!stats.data) return null;
  const { handsPlayed, handsWon, netResult } = stats.data;
  return (
    <dl className="flex gap-2 md:gap-3" data-tour="history-stats">
      <Stat label="Hands played" value={formatChips(handsPlayed)} />
      <Stat label="Hands won" value={formatChips(handsWon)} />
      <Stat label="Net chips" value={signedChips(netResult)} tone={resultColor(netResult)} />
    </dl>
  );
}

function HandRow({ hand }: { hand: HandSummaryResponse }) {
  const { result, detail } = summaryText(hand);
  return (
    <Link
      to={`/history/hands/${hand.id}`}
      className="flex min-h-16 items-center gap-3 rounded-2xl border border-border bg-surface p-3 hover:bg-surface-2 md:gap-4 md:px-4"
    >
      <div className="flex shrink-0 gap-1">
        {hand.holeCards.map((c) => (
          <PlayingCard key={c} code={c} size="xs" />
        ))}
      </div>
      <div className="flex min-w-0 flex-1 flex-col gap-0.5">
        <p className="truncate text-[15px] font-semibold">
          {result}
          {detail && <span className="hidden font-normal text-text-2 sm:inline"> · {detail}</span>}
        </p>
        {detail && <p className="truncate text-[14px] text-text-2 sm:hidden">{detail}</p>}
        <p className="truncate text-[13px] text-muted">
          {time.format(new Date(hand.endedAt))} · {hand.tableName}
          {hand.privateTable && ' (private)'}
          {hand.practice && ' table'} · {formatChips(hand.smallBlind)}/{formatChips(hand.bigBlind)}
          <span className="hidden sm:inline"> · pot {formatChips(hand.pot)}</span>
        </p>
      </div>
      <span className={`shrink-0 text-right text-base font-bold ${resultColor(hand.netResult)}`}>
        <span className="sr-only">Result </span>
        {signedChips(hand.netResult)}
      </span>
      <svg
        viewBox="0 0 24 24"
        className="hidden size-5 shrink-0 text-muted sm:block"
        fill="none"
        stroke="currentColor"
        strokeWidth="2"
        aria-hidden="true"
      >
        <path d="M9 6l6 6-6 6" />
      </svg>
    </Link>
  );
}

const SOURCES: [HandSource, string][] = [
  ['real', 'Real tables'],
  ['practice', 'Practice'],
];

function SourceSwitch({
  value,
  onChange,
}: {
  value: HandSource;
  onChange: (s: HandSource) => void;
}) {
  return (
    <div
      role="radiogroup"
      aria-label="Which hands"
      data-tour="history-source"
      className="flex rounded-[12px] border border-border bg-surface p-1 sm:self-start"
    >
      {SOURCES.map(([id, label]) => (
        <button
          key={id}
          type="button"
          role="radio"
          aria-checked={value === id}
          onClick={() => onChange(id)}
          className={`min-h-10 flex-1 rounded-[9px] px-3 text-[14px] font-semibold sm:flex-none sm:px-4 ${
            value === id ? 'bg-accent text-on-accent' : 'text-text-2 hover:bg-surface-2'
          }`}
        >
          {label}
        </button>
      ))}
    </div>
  );
}

/**
 * The History tab: your totals, then your hands by day, newest first. A switch shows your
 * practice hands instead (kept 90 days).
 */
export function HistoryPage() {
  const { api } = useServices();
  const [params, setParams] = useSearchParams();
  const source: HandSource = params.get('source') === 'practice' ? 'practice' : 'real';
  const practice = source === 'practice';
  const hands = useInfiniteQuery({
    queryKey: ['hands', source],
    queryFn: ({ pageParam }) => api.hands(pageParam, 20, source),
    initialPageParam: undefined as number | undefined,
    getNextPageParam: (last) => (last.hasMore ? last.hands.at(-1)?.id : undefined),
  });
  const all = hands.data?.pages.flatMap((p) => p.hands) ?? [];
  // Re-checked every minute, so "Today" turns into "Yesterday" after midnight.
  const now = useNow(60_000);
  const groups = groupByDay(all, new Date(now));

  return (
    <main className="mx-auto flex w-full max-w-[880px] flex-1 flex-col gap-5 px-4 py-6 md:py-8">
      <div className="flex flex-col gap-1">
        <h1 className="text-2xl font-bold">Hand history</h1>
        <p className="text-[14px] text-muted">
          {practice
            ? 'Your hands against the bots from the last 90 days. Only you can see them.'
            : 'Every hand you played at the public and private tables.'}
        </p>
      </div>

      <SourceSwitch
        value={source}
        onChange={(s) => setParams(s === 'practice' ? { source: s } : {}, { replace: true })}
      />

      {!practice && <Stats />}

      {hands.isError && <Alert tone="error">{hands.error.message}</Alert>}
      {hands.isPending && <p className="text-muted">Loading your hands…</p>}
      {hands.isSuccess && all.length === 0 && (
        <div
          data-tour="history-empty"
          className="flex flex-col items-start gap-3 rounded-2xl border border-border bg-surface p-5"
        >
          <p className="text-text-2">
            {practice
              ? 'No practice hands in the last 90 days. Hands you play against the bots show up here.'
              : 'No hands yet. Hands you play at the lobby’s tables show up here.'}
          </p>
          <Link
            to={practice ? '/practice' : '/lobby'}
            className="inline-flex min-h-11 items-center rounded-[10px] bg-accent px-5 text-[15px] font-bold text-on-accent hover:bg-accent-hover"
          >
            {practice ? 'Practice against bots' : 'Go to the lobby'}
          </Link>
        </div>
      )}

      {groups.map((g) => (
        <section key={g.label} aria-label={g.label} className="flex flex-col gap-2">
          <h2 className="text-[13px] font-semibold uppercase tracking-[.06em] text-muted">
            {g.label}
          </h2>
          <ul className="flex flex-col gap-2">
            {g.hands.map((h) => (
              <li key={h.id} data-tour="history-hand">
                <HandRow hand={h} />
              </li>
            ))}
          </ul>
        </section>
      ))}

      {hands.hasNextPage && (
        <button
          type="button"
          onClick={() => hands.fetchNextPage()}
          disabled={hands.isFetchingNextPage}
          className="min-h-11 self-center rounded-[10px] border border-border px-5 text-[15px] font-semibold text-text-2 hover:bg-surface disabled:opacity-60"
        >
          {hands.isFetchingNextPage ? 'Loading…' : 'Show older hands'}
        </button>
      )}
    </main>
  );
}
