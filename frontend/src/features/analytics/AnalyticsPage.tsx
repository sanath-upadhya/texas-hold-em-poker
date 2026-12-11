import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { useSearchParams } from 'react-router';
import { useServices } from '../../app/services';
import { browserTimeZone, RANGES, rangeFromParam } from '../../core/analytics/analytics';
import { Alert } from '../../ui/Alert';
import { formatChips } from '../../ui/format';
import { DailyChart } from './DailyChart';

const TIME = new Intl.DateTimeFormat('en-US', { hour: 'numeric', minute: '2-digit' });

function Tile({ label, value, note }: { label: string; value: number; note: string }) {
  return (
    <div className="flex min-w-0 flex-col gap-1 rounded-2xl border border-border bg-surface p-3.5 md:p-4">
      <p className="text-[12px] font-semibold uppercase tracking-[.06em] text-muted">{label}</p>
      <p className="text-2xl font-bold tabular-nums md:text-[28px]">{formatChips(value)}</p>
      <p className="text-[13px] text-text-2">{note}</p>
    </div>
  );
}

/** "25%" of sign-ups; a dash when there were none. */
function invitesShare(fromInvites: number, all: number): string {
  return all > 0 ? `${Math.round((fromInvites / all) * 100)}%` : '–';
}

/** The Analytics tab (analytics staff and admins): sign-ups, active players and hands per day. */
export function AnalyticsPage() {
  const { api } = useServices();
  const [params, setParams] = useSearchParams();
  const days = rangeFromParam(params.get('days'));
  const [timeZone] = useState(browserTimeZone);
  const summary = useQuery({
    queryKey: ['analytics', days, timeZone],
    queryFn: () => api.analyticsSummary(days, timeZone),
    // The server works the numbers out at most every 5 minutes; "playing now" is live.
    refetchInterval: 60_000,
  });
  const s = summary.data;
  const tables = s?.tablesInPlay === 1 ? 'table' : 'tables';

  return (
    <main className="mx-auto flex w-full max-w-[1040px] flex-1 flex-col gap-5 px-4 py-6 md:py-8">
      <div className="flex flex-col gap-1">
        <h1 className="text-2xl font-bold">Analytics</h1>
        <p className="text-[14px] text-muted">
          How many people sign up and play. Only analytics staff and admins can see this tab.
        </p>
      </div>

      <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
        <div
          role="radiogroup"
          aria-label="Range"
          className="flex rounded-xl border border-border bg-surface p-1"
        >
          {RANGES.map((r) => (
            <button
              key={r.days}
              type="button"
              role="radio"
              aria-checked={r.days === days}
              onClick={() => setParams({ days: String(r.days) }, { replace: true })}
              className={`min-h-11 flex-1 whitespace-nowrap rounded-lg px-2 text-[15px] font-semibold sm:flex-none sm:px-4 ${
                r.days === days ? 'bg-accent text-on-accent' : 'text-text-2 hover:text-text'
              }`}
            >
              {r.label}
            </button>
          ))}
        </div>
        {s && (
          <p className="text-[13px] text-muted">
            Days in your time zone ({s.timeZone}) · updated {TIME.format(new Date(s.updatedAt))}
          </p>
        )}
      </div>

      {summary.isError && <Alert tone="error">{summary.error.message}</Alert>}
      {summary.isPending && <p className="text-muted">Loading the numbers…</p>}

      {s && (
        <>
          <div className="grid grid-cols-2 gap-2.5 md:grid-cols-3 md:gap-3 lg:grid-cols-5">
            <Tile
              label="Registered"
              value={s.registered}
              note={`+${formatChips(s.signUps)} in ${s.days} days · ${formatChips(s.registered - s.deleted)} still active`}
            />
            <Tile
              label="Deleted accounts"
              value={s.deleted}
              note={`${formatChips(s.deletions)} in ${s.days} days: ${formatChips(s.deletions - s.deletionsByAdmin)} by the player, ${formatChips(s.deletionsByAdmin)} by an admin`}
            />
            <Tile
              label="Active players"
              value={s.activePlayers}
              note={`played a hand in ${s.days} days`}
            />
            <Tile label="Hands played" value={s.handsPlayed} note={`in ${s.days} days`} />
            <Tile
              label="Playing now"
              value={s.playingNow}
              note={`seated at ${formatChips(s.tablesInPlay)} ${tables}`}
            />
          </div>

          <div className="grid grid-cols-2 gap-2.5 md:gap-3">
            <Tile
              label="Sign-ups from invites"
              value={s.invites.signUps}
              note={`${invitesShare(s.invites.signUps, s.signUps)} of ${formatChips(s.signUps)} sign-ups in ${s.days} days`}
            />
            <Tile
              label="Invite bonuses paid"
              value={s.invites.paid}
              note={`${formatChips(s.invites.chipsPaid)} chips in ${s.days} days · ${formatChips(s.invites.heldNow)} held now · ${formatChips(s.invites.notPaid)} not paid`}
            />
          </div>

          <div className="grid gap-5 lg:grid-cols-2">
            <DailyChart
              title="Sign-ups per day"
              note={`${formatChips(s.signUps)} new accounts`}
              days={s.daily}
              measure="signUps"
              kind="bar"
              part={{
                measure: 'inviteSignUps',
                label: 'From invites',
                restLabel: 'Other sign-ups',
              }}
            />
            <DailyChart
              title="Deletions per day"
              note={`${formatChips(s.deletions)} accounts deleted`}
              days={s.daily}
              measure="deletions"
              kind="bar"
            />
          </div>
          <div className="grid gap-5 lg:grid-cols-2">
            <DailyChart
              title="Active players per day"
              note="Players dealt into at least one hand"
              days={s.daily}
              measure="activePlayers"
              kind="line"
            />
            <DailyChart
              title="Hands played per day"
              note={`${formatChips(s.handsPlayed)} hands, public and private tables`}
              days={s.daily}
              measure="handsPlayed"
              kind="bar"
            />
          </div>
        </>
      )}
    </main>
  );
}
