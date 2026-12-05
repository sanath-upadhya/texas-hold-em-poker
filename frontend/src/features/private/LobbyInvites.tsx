import { useMutation } from '@tanstack/react-query';
import { useNavigate } from 'react-router';
import { useServices } from '../../app/services';
import type { ReceivedInviteResponse } from '../../core/api/types';
import { Alert } from '../../ui/Alert';
import { Avatar } from '../../ui/Avatar';
import { Button } from '../../ui/Button';
import { blindsAndClock, sentAgo } from './format';
import { FeltIcon } from './parts';
import { useInvitations } from './useInvitations';

/** Top of the lobby: invites to private tables waiting for your answer, with Join and Decline. */
export function LobbyInvites() {
  const invitations = useInvitations();
  const invites = invitations.data ?? [];
  if (invites.length === 0) return null;
  return (
    <section aria-labelledby="invites-heading" className="flex flex-col gap-3">
      <h2
        id="invites-heading"
        className="text-[13px] font-semibold uppercase tracking-[.08em] text-muted"
      >
        Invites for you
      </h2>
      <ul className="grid gap-3 md:grid-cols-2">
        {invites.map((invite) => (
          <li key={invite.id}>
            <InviteCard invite={invite} />
          </li>
        ))}
      </ul>
    </section>
  );
}

function InviteCard({ invite }: { invite: ReceivedInviteResponse }) {
  const { api, queryClient } = useServices();
  const navigate = useNavigate();
  const refresh = () => {
    void queryClient.invalidateQueries({ queryKey: ['invitations'] });
    void queryClient.invalidateQueries({ queryKey: ['private-tables'] });
  };
  const accept = useMutation({
    mutationFn: () => api.acceptInvite(invite.id),
    onSuccess: (table) => {
      refresh();
      void navigate(`/tables/${table.id}`);
    },
  });
  const decline = useMutation({
    mutationFn: () => api.declineInvite(invite.id),
    onSuccess: refresh,
  });
  const error = accept.error ?? decline.error;

  return (
    <article
      aria-label={`${invite.invitedBy} invited you to ${invite.name}`}
      className="flex flex-col gap-3 rounded-2xl border border-accent/50 bg-[color-mix(in_srgb,var(--color-accent)_8%,var(--color-surface))] p-4"
    >
      <p className="flex items-center gap-2 text-[14px] text-text-2">
        <Avatar avatar={invite.invitedByAvatar} username={invite.invitedBy} className="size-6" />
        <span>
          <strong className="text-text">{invite.invitedBy}</strong> invited you ·{' '}
          <span className="text-muted">{sentAgo(invite.sentAt)}</span>
        </span>
      </p>
      <div className="flex items-center gap-3.5">
        <FeltIcon />
        <div className="flex min-w-0 flex-1 flex-col gap-0.5">
          <h3 className="truncate text-base font-semibold">{invite.name}</h3>
          <p className="text-[13px] text-muted">{blindsAndClock(invite)}</p>
          <p className="text-[13px] text-success">
            {invite.players}/{invite.maxSeats} seated
          </p>
        </div>
      </div>
      {error && <Alert tone="error">{error.message}</Alert>}
      <div className="flex gap-2">
        <Button
          variant="secondary"
          className="flex-1 sm:flex-none"
          loading={decline.isPending}
          disabled={accept.isPending}
          onClick={() => decline.mutate()}
        >
          Decline
        </Button>
        <Button
          className="flex-1 sm:flex-none"
          loading={accept.isPending}
          disabled={decline.isPending}
          onClick={() => accept.mutate()}
        >
          Join table
        </Button>
      </div>
    </article>
  );
}
