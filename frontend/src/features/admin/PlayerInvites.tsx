import { useMutation, useQuery } from '@tanstack/react-query';
import { useEffect, useState } from 'react';
import { Link, useLocation } from 'react-router';
import { useServices } from '../../app/services';
import { formatWhen } from '../../core/admin/admin';
import { invitedByBonusText, inviteStateText } from '../../core/admin/invites';
import { ApiError } from '../../core/api/errors';
import type { AdminPlayerInvitesResponse } from '../../core/api/types';
import { Alert } from '../../ui/Alert';
import { Button } from '../../ui/Button';
import { formatChips } from '../../ui/format';
import { TextField } from '../../ui/TextField';

const card = 'rounded-2xl border border-border bg-surface p-5 md:p-6';
const heading = 'text-[13px] font-semibold uppercase tracking-[.08em] text-muted';

function NameLink({ name }: { name: string }) {
  if (name === 'Deleted player') return <span className="font-semibold">{name}</span>;
  return (
    <Link
      to={`/admin/users/${encodeURIComponent(name)}`}
      className="font-semibold text-accent hover:underline"
    >
      {name}
    </Link>
  );
}

/**
 * The player page's Invites section: their invite code (reset it, or unpause it if it was paused),
 * who invited them, and who signed up through their invites with each bonus.
 */
export function PlayerInvites({ username, self }: { username: string; self: boolean }) {
  const { api, queryClient } = useServices();
  const key = ['admin', 'player-invites', username.toLowerCase()];
  const invites = useQuery({ queryKey: key, queryFn: () => api.adminPlayerInvites(username) });
  const [panel, setPanel] = useState<'reset' | 'unpause' | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const { hash } = useLocation();
  const loaded = invites.data !== undefined;
  // Admin › Invites links here with #invites.
  useEffect(() => {
    if (loaded && hash === '#invites') document.getElementById('invites')?.scrollIntoView?.();
  }, [loaded, hash]);

  const done = (updated: AdminPlayerInvitesResponse, message: string) => {
    queryClient.setQueryData(key, updated);
    void queryClient.invalidateQueries({ queryKey: ['admin', 'actions'] });
    void queryClient.invalidateQueries({ queryKey: ['admin', 'invites'] });
    void queryClient.invalidateQueries({ queryKey: ['admin', 'user', username.toLowerCase()] });
    setPanel(null);
    setNotice(message);
  };

  return (
    <section
      id="invites"
      className={`${card} flex flex-col gap-4`}
      aria-labelledby="invites-heading"
    >
      <h2 id="invites-heading" className="text-lg font-semibold">
        Invites
      </h2>
      {invites.isPending && <p className="text-muted">Loading invites…</p>}
      {invites.isError && <Alert tone="error">{invites.error.message}</Alert>}
      {notice && (
        <Alert tone="success" onDismiss={() => setNotice(null)}>
          {notice}
        </Alert>
      )}
      {invites.data && (
        <InvitesBody
          i={invites.data}
          username={username}
          self={self}
          panel={panel}
          setPanel={(p) => {
            setNotice(null);
            setPanel(p);
          }}
          onDone={done}
        />
      )}
    </section>
  );
}

function InvitesBody({
  i,
  username,
  self,
  panel,
  setPanel,
  onDone,
}: {
  i: AdminPlayerInvitesResponse;
  username: string;
  self: boolean;
  panel: 'reset' | 'unpause' | null;
  setPanel: (p: 'reset' | 'unpause' | null) => void;
  onDone: (u: AdminPlayerInvitesResponse, message: string) => void;
}) {
  const held = i.invites.filter((x) => x.state === 'HELD').length;
  return (
    <>
      <dl className="grid grid-cols-2 gap-x-4 gap-y-3 text-[14px] md:grid-cols-4">
        <div className="flex flex-col gap-0.5">
          <dt className="text-[12px] text-muted">Invite code</dt>
          <dd className="font-mono font-semibold">
            {i.code ?? <span className="font-sans font-normal text-muted">None yet</span>}
          </dd>
        </div>
        <div className="flex flex-col gap-0.5">
          <dt className="text-[12px] text-muted">Code status</dt>
          <dd className={i.pausedAt ? 'font-semibold text-danger-text' : 'text-success'}>
            {i.pausedAt ? `Paused ${formatWhen(i.pausedAt)}` : 'Working'}
          </dd>
        </div>
        <div className="flex flex-col gap-0.5">
          <dt className="text-[12px] text-muted">Bonuses this month</dt>
          <dd className="tabular-nums">
            {i.paidThisMonth} of {i.monthlyCap}
          </dd>
        </div>
        <div className="flex flex-col gap-0.5">
          <dt className="text-[12px] text-muted">Bonus chips earned</dt>
          <dd className="tabular-nums">{formatChips(i.earnedChips)}</dd>
        </div>
      </dl>

      <p className="text-[14px] text-text-2">
        {i.invitedBy ? (
          <>
            Invited by <NameLink name={i.invitedBy.username} />
            {i.invitedBy.table && ' to a private table'} on {formatWhen(i.invitedBy.joinedAt)}.
            Bonus: {invitedByBonusText(i.invitedBy.state, i.invitedBy.reason)}.
          </>
        ) : (
          'Signed up without an invite.'
        )}
      </p>

      <div className="flex flex-wrap gap-2.5">
        <Button
          variant="secondary"
          aria-expanded={panel === 'reset'}
          onClick={() => setPanel('reset')}
        >
          Reset invite code
        </Button>
        {i.pausedAt && !self && (
          <Button
            variant="secondary"
            aria-expanded={panel === 'unpause'}
            onClick={() => setPanel('unpause')}
          >
            Unpause invite code
          </Button>
        )}
      </div>
      {panel !== null && (
        <CodePanel
          kind={panel}
          username={username}
          paused={i.pausedAt !== null}
          onCancel={() => setPanel(null)}
          onDone={onDone}
        />
      )}

      <h3 className={heading}>
        Who they invited ({i.invites.length})
        {held > 0 && (
          <>
            {' · '}
            <Link
              to="/admin?tab=invites"
              className="normal-case tracking-normal text-accent hover:underline"
            >
              {held} held: decide in Invites
            </Link>
          </>
        )}
      </h3>
      {i.invites.length === 0 ? (
        <p className="text-[14px] text-muted">No one has signed up through their invites.</p>
      ) : (
        <ul className="flex flex-col text-[14px]">
          {i.invites.map((x) => (
            <li
              key={x.id}
              className="flex items-start justify-between gap-3 border-b border-border py-2.5 last:border-0"
            >
              <span className="flex min-w-0 flex-col">
                <NameLink name={x.username} />
                <span className="text-[12px] text-muted">
                  Joined {formatWhen(x.joinedAt)}
                  {x.table && ' · private table link'}
                  {x.decidedBy && ` · decided by ${x.decidedBy}`}
                </span>
              </span>
              <span
                className={`shrink-0 text-right ${x.state === 'PAID' ? 'font-semibold text-success' : x.state === 'HELD' ? 'font-semibold text-accent' : 'text-text-2'}`}
              >
                {inviteStateText(x.state, x.reason, x.hands, i.handsNeeded, x.bonusChips)}
              </span>
            </li>
          ))}
        </ul>
      )}
    </>
  );
}

function CodePanel({
  kind,
  username,
  paused,
  onCancel,
  onDone,
}: {
  kind: 'reset' | 'unpause';
  username: string;
  paused: boolean;
  onCancel: () => void;
  onDone: (u: AdminPlayerInvitesResponse, message: string) => void;
}) {
  const { api } = useServices();
  const [reason, setReason] = useState('');
  const save = useMutation({
    mutationFn: () =>
      kind === 'reset'
        ? api.adminResetInviteCode(username, reason)
        : api.adminUnpauseInviteCode(username, reason),
    onSuccess: (updated) =>
      onDone(
        updated,
        kind === 'reset'
          ? `Gave ${username} a new invite code. Their old link no longer works.`
          : `Unpaused ${username}'s invite code. Their link works again.`,
      ),
  });
  const error =
    save.error instanceof ApiError
      ? save.error.message
      : save.error
        ? 'Something went wrong. Try again.'
        : null;
  return (
    <form
      noValidate
      aria-label={
        kind === 'reset' ? `Reset ${username}'s invite code?` : `Unpause ${username}'s invite code?`
      }
      className="flex flex-col gap-4 rounded-xl border border-border bg-bg/40 p-4 md:p-5"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate();
      }}
    >
      <h3 className="text-[16px] font-semibold">
        {kind === 'reset'
          ? `Reset ${username}'s invite code?`
          : `Unpause ${username}'s invite code?`}
      </h3>
      {error && <Alert tone="error">{error}</Alert>}
      <p className="text-[14px] text-text-2">
        {kind === 'reset'
          ? `Links and codes they've shared stop working, and they get a new one on their profile.${paused ? ' The new code stays paused until you unpause it.' : ''} Friends they already brought are kept.`
          : 'Their invite link works again. Another burst of sign-ups pauses it again.'}
      </p>
      <TextField
        label="Reason (optional)"
        maxLength={200}
        value={reason}
        hint="Kept in the activity log."
        onChange={(e) => setReason(e.target.value)}
      />
      <div className="flex flex-wrap gap-2.5">
        <Button type="submit" loading={save.isPending}>
          {kind === 'reset' ? 'Reset code' : 'Unpause code'}
        </Button>
        <Button type="button" variant="ghost" onClick={onCancel}>
          Cancel
        </Button>
      </div>
    </form>
  );
}
