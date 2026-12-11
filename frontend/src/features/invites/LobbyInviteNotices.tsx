import { useMutation, useQuery } from '@tanstack/react-query';
import { useEffect } from 'react';
import { Link } from 'react-router';
import { useServices } from '../../app/services';
import type { InviteNoticeResponse, InviteNoticesResponse } from '../../core/api/types';
import { Avatar } from '../../ui/Avatar';
import { Button } from '../../ui/Button';
import { formatChips } from '../../ui/format';

const SHOWN = 3;
const CHECK_EVERY_MS = 60_000;

/**
 * Top of the lobby, for an inviter: who just joined through your invite, and bonuses paid, with
 * View (the profile's Invite friends card) and Dismiss.
 */
export function LobbyInviteNotices() {
  const { api, queryClient } = useServices();
  const notices = useQuery({
    queryKey: ['invite-notices'],
    queryFn: api.inviteNotices,
    refetchInterval: CHECK_EVERY_MS,
  });
  const dismiss = useMutation({
    mutationFn: api.dismissInviteNotices,
    onSuccess: () => {
      queryClient.setQueryData<InviteNoticesResponse>(['invite-notices'], (old) =>
        old ? { ...old, notices: [] } : old,
      );
      void queryClient.invalidateQueries({ queryKey: ['invites'] });
    },
  });
  const data = notices.data;
  // A bonus went to the balance: show the new balance in the header.
  const paid = data?.notices.filter((n) => n.kind === 'PAID').length ?? 0;
  useEffect(() => {
    if (paid > 0) void queryClient.invalidateQueries({ queryKey: ['me'] });
  }, [paid, queryClient]);
  if (!data || data.notices.length === 0) return null;
  const more = data.notices.length - SHOWN;

  return (
    <section
      aria-label="Invite news"
      className="flex flex-col gap-3 rounded-2xl border border-accent/50 bg-[color-mix(in_srgb,var(--color-accent)_8%,var(--color-surface))] px-4 py-3"
    >
      <ul className="flex flex-col gap-2.5">
        {data.notices.slice(0, SHOWN).map((n) => (
          <li key={`${n.kind}-${n.username}`} className="flex items-center gap-3">
            <Avatar avatar={n.avatar} username={n.username} className="size-8 shrink-0" />
            <span className="min-w-0 flex-1 text-[15px]">{noticeText(n, data)}</span>
          </li>
        ))}
      </ul>
      {more > 0 && <p className="text-[14px] text-muted">And {more} more on your profile.</p>}
      <div className="flex flex-wrap justify-end gap-2">
        <Button variant="ghost" loading={dismiss.isPending} onClick={() => dismiss.mutate()}>
          Dismiss
        </Button>
        <Link
          to="/profile#invite"
          className="inline-flex min-h-11 items-center justify-center rounded-[10px] px-4 font-semibold text-accent hover:text-accent-hover"
        >
          View invites
        </Link>
      </div>
    </section>
  );
}

function noticeText(n: InviteNoticeResponse, rules: InviteNoticesResponse) {
  const name = <strong>{n.username}</strong>;
  if (n.kind === 'PAID') {
    return (
      <>
        <strong className="text-accent">+{formatChips(n.chips ?? 0)} chips.</strong> {name} played
        their first {rules.handsNeeded} hands.
      </>
    );
  }
  return (
    <>
      {name} joined from your invite. You're friends now.
      {rules.bonusChips > 0 &&
        ` You'll get ${formatChips(rules.bonusChips)} chips once they've played ${rules.handsNeeded} hands.`}
    </>
  );
}
