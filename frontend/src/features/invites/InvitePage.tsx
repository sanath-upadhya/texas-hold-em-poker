import { useMutation, useQuery } from '@tanstack/react-query';
import { Link, Navigate, useParams } from 'react-router';
import { useAuth, useServices } from '../../app/services';
import { ApiError } from '../../core/api/errors';
import type { InviterResponse } from '../../core/api/types';
import { normalizePersonalCode, savePendingPersonalInvite } from '../../core/invites/invites';
import { FRIENDS_QUERY_KEY } from '@sanath-upadhya/friends';
import { Alert, Button } from '@sanath-upadhya/ui';
import { Avatar } from '../../ui/Avatar';

/**
 * /invite/:code, where a player's invite link opens. Signed out: the code is remembered and the
 * visitor goes to sign-up, where it's sent along with their details. Signed in: who invited them,
 * and Add as a friend.
 */
export function InvitePage() {
  const token = useAuth((s) => s.token);
  const code = normalizePersonalCode(useParams().code ?? '');
  if (!token) {
    savePendingPersonalInvite(code);
    return <Navigate to="/register" replace />;
  }
  return <SignedInInvite code={code} />;
}

function SignedInInvite({ code }: { code: string }) {
  const { api } = useServices();
  const inviter = useQuery({
    queryKey: ['inviter', code],
    queryFn: () => api.inviter(code),
    retry: false,
  });
  const me = useQuery({ queryKey: ['me'], queryFn: api.me });
  const gone = inviter.error instanceof ApiError && inviter.error.status === 404;

  return (
    <main className="mx-auto flex w-full max-w-md flex-col gap-6 px-4 py-10">
      {inviter.isPending && <p className="text-center text-muted">Loading the invite…</p>}
      {gone && (
        <div className="flex flex-col gap-3 rounded-2xl border border-border bg-surface p-6">
          <h1 className="text-xl font-semibold">This invite doesn't work anymore</h1>
          <p className="text-[15px] text-text-2">
            The player may have made a new link. Ask them for it, or add them as a friend by
            username on your profile.
          </p>
          <LobbyLink />
        </div>
      )}
      {inviter.isError && !gone && (
        <Alert tone="error">Couldn't load the invite. {inviter.error.message}</Alert>
      )}
      {inviter.data && me.data && (
        <Invite inviter={inviter.data} own={inviter.data.username === me.data.username} />
      )}
    </main>
  );
}

function Invite({ inviter, own }: { inviter: InviterResponse; own: boolean }) {
  const { friends, queryClient } = useServices();
  const add = useMutation({
    mutationFn: () => friends.request(inviter.username),
    onSuccess: (next) => queryClient.setQueryData(FRIENDS_QUERY_KEY, next),
  });
  const nowFriends = add.data?.friends.some((f) => f.username === inviter.username) ?? false;

  return (
    <div className="flex flex-col gap-5 rounded-2xl border border-border bg-surface p-6">
      <div className="flex items-center gap-3">
        <Avatar avatar={inviter.avatar} username={inviter.username} className="size-12" />
        <h1 className="text-lg font-semibold">
          {own ? 'This is your invite link' : `${inviter.username} invited you to Hold'em`}
        </h1>
      </div>
      {own ? (
        <p className="text-[15px] text-text-2">
          Send it to friends who don't play yet. When they sign up through it, you become friends.
        </p>
      ) : (
        <>
          <p className="text-[15px] text-text-2">
            You already have an account. You can still add {inviter.username} as a friend.
          </p>
          {add.error && <Alert tone="error">{add.error.message}</Alert>}
          {add.isSuccess ? (
            <Alert tone="success">
              {nowFriends
                ? `You and ${inviter.username} are friends now.`
                : `Friend request sent to ${inviter.username}.`}
            </Alert>
          ) : (
            <Button loading={add.isPending} onClick={() => add.mutate()}>
              Add {inviter.username} as a friend
            </Button>
          )}
        </>
      )}
      <LobbyLink />
    </div>
  );
}

function LobbyLink() {
  return (
    <Link
      to="/lobby"
      className="inline-flex min-h-11 items-center justify-center font-semibold text-accent hover:text-accent-hover"
    >
      Go to the lobby
    </Link>
  );
}
