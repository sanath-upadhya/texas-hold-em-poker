import { useMutation, useQuery } from '@tanstack/react-query';
import { useEffect, useId, useState } from 'react';
import { useServices } from '../../app/services';
import { bonusText, personalInviteLink, personalInviteMessage } from '../../core/invites/invites';
import { Alert } from '../../ui/Alert';
import { Avatar } from '../../ui/Avatar';
import { Button } from '../../ui/Button';
import type { InvitesResponse, JoinedPlayerResponse } from '../../core/api/types';
import { formatChips, formatDate } from '../../ui/format';

const heading = 'text-[13px] font-semibold uppercase tracking-[.08em] text-muted';

/**
 * On the profile: your invite link and code for friends who don't play yet (Copy, Share, New
 * link), and who signed up through your invites. Everyone who joins becomes your friend.
 */
export function InviteFriendsSection() {
  const { api, queryClient } = useServices();
  const titleId = useId();
  const invites = useQuery({ queryKey: ['invites'], queryFn: api.invites });
  const [copied, setCopied] = useState(false);
  const [confirmNew, setConfirmNew] = useState(false);
  const newLink = useMutation({
    mutationFn: api.newPersonalInviteCode,
    onSuccess: (next) => {
      queryClient.setQueryData(['invites'], next);
      setConfirmNew(false);
      setCopied(false);
    },
  });

  useEffect(() => {
    if (!copied) return;
    const timer = setTimeout(() => setCopied(false), 2500);
    return () => clearTimeout(timer);
  }, [copied]);

  const data = invites.data;
  const link = data ? personalInviteLink(window.location.origin, data.code) : '';
  const message = data ? personalInviteMessage(link, data.code) : '';
  const canShare = typeof navigator.share === 'function';

  async function copy() {
    try {
      await navigator.clipboard.writeText(message);
      setCopied(true);
    } catch {
      // No clipboard (an old browser or no permission): select the link to copy by hand.
      document.getElementById(`${titleId}-link`)?.focus();
    }
  }

  async function share() {
    try {
      await navigator.share({ title: "Play Hold'em with me", text: message });
    } catch {
      // Cancelled, or the share sheet failed: nothing to do.
    }
  }

  return (
    <section
      id="invite"
      data-tour="profile-invite"
      aria-labelledby={titleId}
      className="flex scroll-mt-4 flex-col gap-5 rounded-2xl border border-border bg-surface p-5 md:p-6"
    >
      <div className="flex flex-col gap-1">
        <h2 id={titleId} className="text-xl font-semibold">
          Invite friends
        </h2>
        <p className="text-[15px] text-text-2">
          Send this link to friends who don't play yet. When they sign up through it, you become
          friends.
          {data && data.bonusChips > 0 && (
            <>
              {' '}
              You get <strong className="text-text">
                {formatChips(data.bonusChips)} chips
              </strong>{' '}
              for each one who plays {data.handsNeeded} hands, up to {data.monthlyCap} a month.
            </>
          )}
        </p>
      </div>

      {invites.isPending && <p className="text-muted">Loading your invite link…</p>}
      {invites.isError && (
        <Alert tone="error">Couldn't load your invite link. {invites.error.message}</Alert>
      )}
      {data && (
        <>
          {data.paused && (
            <Alert tone="error">
              Your invite link is paused for now: a lot of people signed up through it at once, so
              we're checking it. It works again once we have.
            </Alert>
          )}
          <div className="flex gap-2">
            <input
              id={`${titleId}-link`}
              readOnly
              value={link}
              aria-label="Your invite link"
              onFocus={(e) => e.currentTarget.select()}
              className="h-11 min-w-0 flex-1 rounded-[10px] border border-border bg-bg px-3 text-[14px] text-text-2"
            />
            <Button onClick={() => void copy()}>{copied ? 'Copied' : 'Copy invite'}</Button>
          </div>
          <p role="status" className="sr-only">
            {copied ? 'Invite copied' : ''}
          </p>

          <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-border bg-surface-2 px-4 py-3">
            <div className="flex flex-col">
              <span className={heading}>Or share the code</span>
              <span
                className="font-mono text-2xl font-bold tracking-[.2em]"
                aria-label={`Invite code ${data.code.split('').join(' ')}`}
              >
                {data.code}
              </span>
            </div>
            {canShare && (
              <Button variant="secondary" onClick={() => void share()}>
                Share…
              </Button>
            )}
          </div>

          {newLink.error && <Alert tone="error">{newLink.error.message}</Alert>}
          {confirmNew ? (
            <div className="flex flex-col gap-3 rounded-xl border border-border bg-surface-2 p-3">
              <p className="text-sm text-text">
                Make a new link? The one you've sent stops working, so nobody new can join through
                it.
              </p>
              <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
                <Button variant="secondary" onClick={() => setConfirmNew(false)}>
                  Keep this link
                </Button>
                <Button loading={newLink.isPending} onClick={() => newLink.mutate()}>
                  Make a new link
                </Button>
              </div>
            </div>
          ) : (
            <Button variant="ghost" className="self-start" onClick={() => setConfirmNew(true)}>
              New link
            </Button>
          )}

          {data.bonusChips > 0 && (
            <dl className="grid grid-cols-2 gap-3">
              <div className="rounded-xl border border-border bg-surface-2 px-4 py-3">
                <dt className={heading}>Bonus earned</dt>
                <dd className="text-xl font-bold">{formatChips(data.earnedChips)}</dd>
              </div>
              <div className="rounded-xl border border-border bg-surface-2 px-4 py-3">
                <dt className={heading}>This month</dt>
                <dd className="text-xl font-bold">
                  {data.paidThisMonth} of {data.monthlyCap}
                </dd>
              </div>
            </dl>
          )}

          <div className="flex flex-col gap-2">
            <h3 className={heading}>
              Joined through your invites{data.joined.length > 0 && ` · ${data.joined.length}`}
            </h3>
            {data.joined.length === 0 ? (
              <p className="text-[15px] text-muted">Nobody yet.</p>
            ) : (
              <ul className="flex flex-col divide-y divide-border">
                {data.joined.map((j) => (
                  <li
                    key={j.joinedAt + (j.username ?? '')}
                    className="flex items-center gap-3 py-2.5"
                  >
                    <Avatar
                      avatar={j.avatar}
                      username={j.username ?? 'Deleted player'}
                      className="size-9"
                    />
                    <div className="flex min-w-0 flex-col">
                      <span className="truncate font-semibold">
                        {j.username ?? 'Deleted player'}
                      </span>
                      <span className="text-[13px] text-muted">
                        Joined {formatDate(j.joinedAt)}
                        {j.fromTable && ' · from your private table'}
                      </span>
                    </div>
                    <BonusStatus joined={j} rules={data} />
                  </li>
                ))}
              </ul>
            )}
          </div>
        </>
      )}
    </section>
  );
}

/** Where a player's invite bonus stands, at the end of their line. */
function BonusStatus({ joined, rules }: { joined: JoinedPlayerResponse; rules: InvitesResponse }) {
  const text = bonusText(joined, rules);
  if (!text) return null;
  const paid = joined.bonus === 'PAID';
  return (
    <span
      className={`ml-auto shrink-0 text-right text-[13px] ${paid ? 'font-semibold text-accent' : 'text-muted'}`}
    >
      {text}
    </span>
  );
}
