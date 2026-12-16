import { useMutation, useQuery } from '@tanstack/react-query';
import { useCallback, useEffect, useRef, useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router';
import { useAuth, useServices, useTour } from '../../app/services';
import { hasSeen } from '../../core/tour/tours';
import { Alert, formatChips } from '@sanath-upadhya/ui';
import type {
  StakeLevelResponse,
  TableSpeedResponse,
  TableSummaryResponse,
} from '../../core/api/types';
import { takePendingInvite } from '../../core/privateTables/invite';
import { FriendRequestsNotice, FriendsOnline } from '@sanath-upadhya/friends';
import { AppearOfflineReminder } from '../friends/AppearOfflineReminder';
import { LobbyInviteNotices } from '../invites/LobbyInviteNotices';
import { LobbyInvites } from '../private/LobbyInvites';
import { PrivateTablesSection } from '../private/PrivateTablesSection';
import { TopUpCard } from '../topup/TopUp';
import { useTopUp, type TopUp } from '../topup/useTopUp';

export function LobbyPage() {
  const { api } = useServices();
  const cachedUser = useAuth((s) => s.user);
  const location = useLocation();
  const navigate = useNavigate();

  // Fresh balance from the server; the user from login is shown until it arrives.
  const me = useQuery({ queryKey: ['me'], queryFn: api.me });
  const user = me.data ?? cachedUser;
  const topUp = useTopUp();

  // Set by the register page. Read on every render (not just the first), because signing in can
  // bring us here before the register page's own navigation arrives with the flag.
  const showWelcome = (location.state as { welcome?: boolean } | null)?.welcome === true;
  const dismissWelcome = useCallback(
    () => navigate(location.pathname, { replace: true, state: null }),
    [navigate, location.pathname],
  );
  // Signed in after opening an invite link: on to the invite.
  useEffect(() => {
    const invite = takePendingInvite();
    if (invite) void navigate(`/join/${encodeURIComponent(invite)}`, { replace: true });
  }, [navigate]);

  // New players get the lobby tour's welcome card once (the server remembers they saw it).
  const startTour = useTour((s) => s.start);
  const tourOffered = useRef(false);
  useEffect(() => {
    if (!me.data || tourOffered.current || hasSeen(me.data, 'lobby')) return;
    tourOffered.current = true;
    startTour('lobby', '/lobby', { welcome: true });
  }, [me.data, startTour]);

  useEffect(() => {
    if (!showWelcome) return;
    const timer = setTimeout(dismissWelcome, 6000);
    return () => clearTimeout(timer);
  }, [showWelcome, dismissWelcome]);

  return (
    <>
      <main className="mx-auto flex w-full max-w-5xl flex-col gap-7 px-4 py-6 md:px-14 md:py-9">
        {showWelcome && user && (
          <Alert tone="success" onDismiss={dismissWelcome}>
            Welcome, {user.username}! {formatChips(user.chipBalance)} chips have been added to your
            account.
          </Alert>
        )}
        {me.isError && !user && (
          <Alert tone="error">Couldn't load your account. {me.error.message}</Alert>
        )}

        <div className="flex flex-col gap-1.5">
          <h1 className="text-3xl font-bold tracking-tight">Lobby</h1>
          <p className="text-[15px] text-muted">
            Press Play to be dealt in at your stakes, join a table yourself, or open a private table
            for friends. Your buy-in comes from your chip balance.
          </p>
        </div>

        <LobbyInvites />

        <LobbyInviteNotices />
        <FriendRequestsNotice />

        <TopUpCard {...topUp} />

        <FriendsOnline footer={<AppearOfflineReminder />} />

        <PrivateTablesSection />

        <TableList balance={user?.chipBalance ?? 0} topUp={topUp} />
      </main>
    </>
  );
}

const SPEED_KEY = 'holdem.lobby.speed';
const DEFAULT_SPEED = 'normal';

function storedSpeed(): string {
  try {
    return localStorage.getItem(SPEED_KEY) ?? DEFAULT_SPEED;
  } catch {
    return DEFAULT_SPEED;
  }
}

/**
 * The stake levels with their tables at the chosen clock speed; refreshed every few seconds so
 * seat counts stay current. The speed the player picked last is remembered on this device.
 */
function TableList({ balance, topUp }: { balance: number; topUp: TopUp }) {
  const { api } = useServices();
  const speeds = useQuery({ queryKey: ['speeds'], queryFn: api.speeds, staleTime: Infinity });
  const levels = useQuery({ queryKey: ['levels'], queryFn: api.levels, refetchInterval: 5000 });
  const [picked, setPicked] = useState(storedSpeed);
  const speedList = speeds.data ?? [];
  // A remembered speed the server no longer offers falls back to the default (the first one).
  const speed = speedList.some((s) => s.id === picked)
    ? picked
    : (speedList[0]?.id ?? DEFAULT_SPEED);
  const pick = (id: string) => {
    setPicked(id);
    try {
      localStorage.setItem(SPEED_KEY, id);
    } catch {
      // Private browsing: the choice just isn't remembered.
    }
  };
  const visible = levels.data?.map((level) => ({
    ...level,
    tables: level.tables.filter((t) => t.speed === speed),
  }));
  const anyTables = visible?.some((level) => level.tables.length > 0) ?? false;

  return (
    <section aria-labelledby="tables-heading" className="flex flex-col gap-3">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2
          id="tables-heading"
          className="text-[13px] font-semibold uppercase tracking-[.08em] text-muted"
        >
          Tables
        </h2>
        {speedList.length > 1 && <SpeedToggle speeds={speedList} value={speed} onChange={pick} />}
      </div>
      {levels.isPending && <p className="text-muted">Loading tables…</p>}
      {levels.isError && (
        <Alert tone="error">Couldn't load the tables. {levels.error.message}</Alert>
      )}
      {visible && !anyTables && (
        <div className="flex flex-col items-center gap-3 rounded-2xl border border-dashed border-border px-6 py-14 text-center">
          <div className="size-12 rounded-xl border-2 border-felt-rail bg-[radial-gradient(circle_at_50%_40%,var(--color-felt-light),var(--color-felt-dark))]" />
          <p className="text-lg font-semibold">No tables are open</p>
          <p className="max-w-sm text-[15px] text-muted">Check back soon.</p>
        </div>
      )}
      {visible && anyTables && (
        <div className="flex flex-col gap-6">
          {visible.map((level) => (
            <StakeLevel
              key={level.id}
              level={level}
              speed={speed}
              balance={balance}
              topUp={topUp}
            />
          ))}
        </div>
      )}
    </section>
  );
}

/** Normal / Turbo: which clock speed the lobby shows and Play seats you at. */
function SpeedToggle({
  speeds,
  value,
  onChange,
}: {
  speeds: TableSpeedResponse[];
  value: string;
  onChange: (id: string) => void;
}) {
  const current = speeds.find((s) => s.id === value);
  return (
    <div className="flex flex-col items-end gap-1">
      <div
        role="group"
        aria-label="Table speed"
        data-tour="speed"
        className="inline-flex rounded-[12px] border border-border bg-surface p-1"
      >
        {speeds.map((s) => (
          <button
            key={s.id}
            type="button"
            aria-pressed={s.id === value}
            onClick={() => onChange(s.id)}
            className={`min-h-11 min-w-20 rounded-[9px] px-4 text-[15px] font-semibold ${
              s.id === value
                ? 'bg-accent text-on-accent'
                : 'text-text-2 hover:bg-surface-2 hover:text-text'
            }`}
          >
            {s.name}
          </button>
        ))}
      </div>
      {current && (
        <p className="text-[12px] text-muted">
          {current.actionSeconds} s per move · {current.timeBankSeconds} s time bank
        </p>
      )}
    </div>
  );
}

/** One stake level: its blinds, a Play button that deals you in at a table, and its tables. */
function StakeLevel({
  level,
  speed,
  balance,
  topUp,
}: {
  level: StakeLevelResponse;
  speed: string;
  balance: number;
  topUp: TopUp;
}) {
  const { api } = useServices();
  const navigate = useNavigate();
  // Too few chips for this level but a free top-up is available: top up, then play.
  const topUpFirst = balance < level.minBuyIn && !!topUp.status?.available;
  const play = useMutation({
    mutationFn: async () => {
      if (topUpFirst) await topUp.claim.mutateAsync();
      return api.play(level.id, speed);
    },
    onSuccess: ({ tableId }) => navigate(`/tables/${tableId}`),
  });
  const seated = level.tables.reduce((sum, t) => sum + t.players, 0);
  const seats = level.tables.reduce((sum, t) => sum + t.maxSeats, 0);
  const ante = level.ante > 0 ? ` · ante ${formatChips(level.ante)}` : '';
  const headingId = `level-${level.id}`;

  return (
    <section aria-labelledby={headingId} className="flex flex-col gap-3">
      <div className="flex items-center gap-3 rounded-2xl border border-border bg-surface-2 p-4">
        <div className="flex min-w-0 flex-1 flex-col gap-0.5">
          <h3 id={headingId} className="text-lg font-bold">
            Blinds {formatChips(level.smallBlind)}/{formatChips(level.bigBlind)}
            {ante}
          </h3>
          <p className="text-[13px] text-muted">
            Buy-in {formatChips(level.minBuyIn)}–{formatChips(level.maxBuyIn)} · {seated}/{seats}{' '}
            seated at {level.tables.length} {level.tables.length === 1 ? 'table' : 'tables'}
          </p>
        </div>
        <button
          type="button"
          onClick={() => play.mutate()}
          disabled={play.isPending}
          data-tour="play"
          aria-label={`${topUpFirst ? 'Top up and play' : 'Play'} at blinds ${formatChips(level.smallBlind)}/${formatChips(level.bigBlind)}`}
          className="inline-flex min-h-11 items-center rounded-[10px] bg-accent px-5 text-[15px] font-bold text-on-accent hover:bg-accent-hover disabled:opacity-60"
        >
          {play.isPending ? 'Dealing you in…' : topUpFirst ? 'Top up and play' : 'Play'}
        </button>
      </div>
      {play.isError && <Alert tone="error">{play.error.message}</Alert>}
      {level.tables.length > 0 && (
        <ul className="grid gap-3 md:grid-cols-2">
          {level.tables.map((table) => (
            <li key={table.id} data-tour="table">
              <TableCard table={table} />
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

function TableCard({ table }: { table: TableSummaryResponse }) {
  const full = table.players >= table.maxSeats;
  const ante = table.ante > 0 ? ` · ante ${formatChips(table.ante)}` : '';
  return (
    <div className="flex items-center gap-3.5 rounded-2xl border border-border bg-surface p-4">
      <div
        className="size-11 shrink-0 rounded-xl border-2 border-felt-rail bg-[radial-gradient(circle_at_50%_40%,var(--color-felt-light),var(--color-felt-dark))]"
        aria-hidden="true"
      />
      <div className="flex min-w-0 flex-1 flex-col gap-0.5">
        <h4 className="truncate text-base font-semibold">{table.name}</h4>
        <p className="text-[13px] text-muted">
          Blinds {formatChips(table.smallBlind)}/{formatChips(table.bigBlind)}
          {ante} · buy-in {formatChips(table.minBuyIn)}–{formatChips(table.maxBuyIn)}
        </p>
        <p className={`text-[13px] ${full ? 'text-muted' : 'text-success'}`}>
          {table.players}/{table.maxSeats} seated
        </p>
      </div>
      <Link
        to={`/tables/${table.id}`}
        aria-label={`${full ? 'Watch' : 'Join'} ${table.name}`}
        className={`inline-flex min-h-11 items-center rounded-[10px] px-4 text-[15px] font-bold ${
          full
            ? 'border border-border text-text-2 hover:bg-surface-2'
            : 'bg-accent text-on-accent hover:bg-accent-hover'
        }`}
      >
        {full ? 'Watch' : 'Join'}
      </Link>
    </div>
  );
}
