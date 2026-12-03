import { useQuery } from '@tanstack/react-query';
import { useCallback, useEffect } from 'react';
import { useLocation, useNavigate } from 'react-router';
import { useAuth, useServices } from '../../app/services';
import { Alert } from '../../ui/Alert';
import { AppHeader } from './AppHeader';
import { formatChips } from './format';

export function LobbyPage() {
  const { api, auth } = useServices();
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
    <div className="flex min-h-dvh flex-col">
      <AppHeader
        username={user?.username}
        balance={user?.chipBalance}
        onLogout={() => auth.getState().signOut()}
      />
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

        <section
          aria-labelledby="tables-heading"
          className="flex flex-col items-center gap-3 rounded-2xl border border-dashed border-border px-6 py-14 text-center"
        >
          <div className="size-12 rounded-xl border-2 border-felt-rail bg-[radial-gradient(circle_at_50%_40%,var(--color-felt-light),var(--color-felt-dark))]" />
          <h2 id="tables-heading" className="text-lg font-semibold">
            No tables yet
          </h2>
          <p className="max-w-sm text-[15px] text-muted">
            Table play is coming soon. Your chips are safe in your account until then.
          </p>
        </section>
      </main>
    </div>
  );
}
