import { useQuery } from '@tanstack/react-query';
import { useCallback, useEffect } from 'react';
import { Link, useLocation, useNavigate } from 'react-router';
import { useAuth, useServices } from '../../app/services';
import { Alert } from '../../ui/Alert';
import type { TableSummaryResponse } from '../../core/api/types';
import { formatChips } from '../../ui/format';

export function LobbyPage() {
  const { api } = useServices();
  const cachedUser = useAuth((s) => s.user);
  const location = useLocation();
  const navigate = useNavigate();

  // Fresh balance from the server; the user from login is shown until it arrives.
  const me = useQuery({ queryKey: ['me'], queryFn: api.me });
  const user = me.data ?? cachedUser;

  // Set by the register page. Read on every render (not just the first), because signing in can
  // bring us here before the register page's own navigation arrives with the flag.
  const showWelcome = (location.state as { welcome?: boolean } | null)?.welcome === true;
  const dismissWelcome = useCallback(
    () => navigate(location.pathname, { replace: true, state: null }),
    [navigate, location.pathname],
  );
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

        <div className="flex flex-col gap-5 md:flex-row md:items-end md:justify-between">
          <div className="flex flex-col gap-1.5">
            <h1 className="text-3xl font-bold tracking-tight">Lobby</h1>
            <p className="text-[15px] text-muted">
              Pick a table. Your buy-in comes from your chip balance.
            </p>
          </div>
          <div className="flex items-center justify-between rounded-2xl border border-border bg-surface p-4 md:flex-col md:items-end md:border-0 md:bg-transparent md:p-0">
            <span className="text-[13px] uppercase tracking-[.08em] text-muted">Chip balance</span>
            <span
              className="text-[30px] font-extrabold text-accent md:text-[34px]"
              aria-live="polite"
            >
              {user ? formatChips(user.chipBalance) : '—'}
            </span>
          </div>
        </div>

        <TableList />
      </main>
    </>
  );
}

/** The running tables; refreshed every few seconds so seat counts stay current. */
function TableList() {
  const { api } = useServices();
  const tables = useQuery({ queryKey: ['tables'], queryFn: api.tables, refetchInterval: 5000 });

  return (
    <section aria-labelledby="tables-heading" className="flex flex-col gap-3">
      <h2
        id="tables-heading"
        className="text-[13px] font-semibold uppercase tracking-[.08em] text-muted"
      >
        Tables
      </h2>
      {tables.isPending && <p className="text-muted">Loading tables…</p>}
      {tables.isError && (
        <Alert tone="error">Couldn't load the tables. {tables.error.message}</Alert>
      )}
      {tables.data?.length === 0 && (
        <div className="flex flex-col items-center gap-3 rounded-2xl border border-dashed border-border px-6 py-14 text-center">
          <div className="size-12 rounded-xl border-2 border-felt-rail bg-[radial-gradient(circle_at_50%_40%,var(--color-felt-light),var(--color-felt-dark))]" />
          <p className="text-lg font-semibold">No tables are open</p>
          <p className="max-w-sm text-[15px] text-muted">Check back soon.</p>
        </div>
      )}
      {tables.data && tables.data.length > 0 && (
        <ul className="grid gap-3 md:grid-cols-2">
          {tables.data.map((table) => (
            <li key={table.id}>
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
        <h3 className="truncate text-base font-semibold">{table.name}</h3>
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
        aria-label={`${full ? 'Watch' : 'Open'} ${table.name}`}
        className={`inline-flex min-h-11 items-center rounded-[10px] px-4 text-[15px] font-bold ${
          full
            ? 'border border-border text-text-2 hover:bg-surface-2'
            : 'bg-accent text-on-accent hover:bg-accent-hover'
        }`}
      >
        {full ? 'Watch' : 'Open'}
      </Link>
    </div>
  );
}
