import { useMutation, useQuery } from '@tanstack/react-query';
import { Link, useNavigate, useParams } from 'react-router';
import { useServices } from '../../app/services';
import { ApiError } from '../../core/api/errors';
import type { PrivateTableInviteResponse } from '../../core/api/types';
import { normalizeInviteCode } from '../../core/privateTables/invite';
import { Alert } from '../../ui/Alert';
import { Avatar } from '../../ui/Avatar';
import { Button } from '../../ui/Button';
import { formatChips } from '../../ui/format';
import { blindsAndClock } from './format';
import { FeltIcon } from './parts';

/** /join/:code, where an invite link opens: the table, who invited you, and Join table. */
export function JoinPage() {
  const { api } = useServices();
  const code = normalizeInviteCode(useParams().code ?? '');
  const invite = useQuery({
    queryKey: ['invite', code],
    queryFn: () => api.invite(code),
    retry: false,
  });
  const gone = invite.error instanceof ApiError && invite.error.status === 404;

  return (
    <main className="mx-auto flex w-full max-w-md flex-col gap-6 px-4 py-10">
      {invite.isPending && <p className="text-center text-muted">Loading the invite…</p>}
      {gone && <InviteGone />}
      {invite.isError && !gone && (
        <Alert tone="error">Couldn't load the invite. {invite.error.message}</Alert>
      )}
      {invite.data && <Invite code={code} invite={invite.data} />}
    </main>
  );
}

function Invite({ code, invite }: { code: string; invite: PrivateTableInviteResponse }) {
  const { api, queryClient } = useServices();
  const navigate = useNavigate();
  const join = useMutation({
    mutationFn: () => api.joinInvite(code),
    onSuccess: (table) => {
      void queryClient.invalidateQueries({ queryKey: ['private-tables'] });
      void queryClient.invalidateQueries({ queryKey: ['tables'] });
      void navigate(`/tables/${table.id}`);
    },
  });
  const full = invite.players >= invite.maxSeats;

  return (
    <div className="flex flex-col gap-5 rounded-2xl border border-border bg-surface p-6">
      <div className="flex items-center gap-3">
        <Avatar avatar={invite.hostAvatar} username={invite.hostName} className="size-12" />
        <p className="text-[15px] text-text-2">
          <span className="font-semibold text-text">{invite.hostName}</span>{' '}
          {invite.member ? 'hosts this private table' : 'invited you to a private table'}
        </p>
      </div>
      <div className="flex items-center gap-3.5 rounded-xl border border-border bg-surface-2 p-4">
        <FeltIcon className="size-14" />
        <div className="flex min-w-0 flex-col gap-0.5">
          <h1 className="truncate text-lg font-bold">{invite.name}</h1>
          <p className="text-[13px] text-muted">
            {blindsAndClock(invite)} · buy-in {formatChips(invite.minBuyIn)}–
            {formatChips(invite.maxBuyIn)}
          </p>
          <p className={`text-[13px] ${full ? 'text-muted' : 'text-success'}`}>
            {invite.players}/{invite.maxSeats} seated
          </p>
        </div>
      </div>

      {invite.closing && (
        <p
          role="status"
          className="rounded-lg bg-surface-2 px-3 py-2 text-center text-sm text-text-2"
        >
          The host is closing this table, so it can't take new players.
        </p>
      )}
      {join.isError && <Alert tone="error">{join.error.message}</Alert>}
      <div className="flex flex-col gap-2">
        {invite.member ? (
          <Link
            to={`/tables/${invite.tableId}`}
            className="inline-flex min-h-11 items-center justify-center rounded-[10px] bg-accent px-4 text-base font-bold text-on-accent hover:bg-accent-hover"
          >
            Go to the table
          </Link>
        ) : (
          <Button
            className="text-base"
            loading={join.isPending}
            disabled={invite.closing}
            onClick={() => join.mutate()}
          >
            Join table
          </Button>
        )}
        <Link
          to="/lobby"
          className="inline-flex min-h-11 items-center justify-center rounded-[10px] border border-border px-4 text-[15px] font-semibold text-text-2 hover:bg-surface-2"
        >
          Not now
        </Link>
      </div>
      <p className="text-center text-[12px] text-muted">
        {full
          ? 'The table is full right now. You can still join and watch, then sit down when a seat opens.'
          : "Your buy-in comes from your chip balance. Hands here don't count on the Leaderboard."}
      </p>
    </div>
  );
}

function InviteGone() {
  return (
    <div className="flex flex-col items-center gap-3 rounded-2xl border border-border bg-surface p-6 text-center">
      <FeltIcon className="size-14" />
      <h1 className="text-xl font-bold">This invite doesn't work anymore</h1>
      <p className="text-[15px] text-muted">
        The table has closed or the host made a new link. Ask them for a fresh one.
      </p>
      <Link
        to="/lobby"
        className="inline-flex min-h-11 items-center font-semibold text-accent hover:text-accent-hover"
      >
        Go to the lobby
      </Link>
    </div>
  );
}
