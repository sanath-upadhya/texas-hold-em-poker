import { keepPreviousData, useMutation, useQuery } from '@tanstack/react-query';
import { useEffect, useId, useState } from 'react';
import { useServices } from '../../app/services';
import type {
  InvitablePlayerResponse,
  SentInviteResponse,
  SentInviteStatus,
} from '../../core/api/types';
import { Alert } from '../../ui/Alert';
import { Avatar } from '../../ui/Avatar';
import { PresenceAvatar } from '../friends/FriendPresence';
import { Button } from '../../ui/Button';

const MIN_LETTERS = 2;
const STATUS_LABEL: Record<SentInviteStatus, string> = {
  WAITING: 'Waiting',
  JOINED: 'Joined',
  DECLINED: 'Declined',
  EXPIRED: 'Expired',
};

/**
 * In the host's invite dialog: one search box over your friends and all players. Empty, it lists
 * your friends (scrolling); as you type, matching friends (anywhere in the name) come first, then
 * other players whose name starts with it (from two letters). Below: everyone invited and how
 * each invite stands.
 */
export function InviteByUsername({ tableId }: { tableId: number }) {
  const { api, queryClient } = useServices();
  const inputId = useId();
  const [text, setText] = useState('');
  const typed = text.trim().toLowerCase();
  const term = useDebounced(text.trim(), 250);
  const searching = term.length >= MIN_LETTERS;

  const friends = useQuery({
    queryKey: ['table-friends', tableId],
    queryFn: () => api.tableFriends(tableId),
    refetchInterval: 10_000,
  });
  const results = useQuery({
    queryKey: ['player-search', tableId, term.toLowerCase()],
    queryFn: () => api.searchPlayers(tableId, term),
    enabled: searching,
    placeholderData: keepPreviousData,
    staleTime: 10_000,
  });
  const sent = useQuery({
    queryKey: ['sent-invites', tableId],
    queryFn: () => api.sentInvites(tableId),
    refetchInterval: 10_000,
  });

  const refresh = () => {
    void queryClient.invalidateQueries({ queryKey: ['sent-invites', tableId] });
    void queryClient.invalidateQueries({ queryKey: ['player-search', tableId] });
    void queryClient.invalidateQueries({ queryKey: ['table-friends', tableId] });
  };
  const invite = useMutation({
    mutationFn: (username: string) => api.invitePlayer(tableId, username),
    onSuccess: refresh,
  });
  const cancel = useMutation({
    mutationFn: (inviteId: number) => api.cancelInvite(tableId, inviteId),
    onSuccess: refresh,
  });
  const error = invite.error ?? cancel.error;

  // Online friends first (the server lists them A to Z).
  const allFriends = (Array.isArray(friends.data) ? friends.data : []).toSorted(
    (a, b) => Number(b.online) - Number(a.online),
  );
  const friendNames = new Set(allFriends.map((f) => f.username.toLowerCase()));
  const shownFriends = typed
    ? allFriends.filter((f) => f.username.toLowerCase().includes(typed))
    : allFriends;
  const others = searching
    ? (results.data ?? []).filter((p) => !friendNames.has(p.username.toLowerCase()))
    : [];
  const row = (p: InvitablePlayerResponse) => (
    <PlayerRow
      key={p.username}
      player={p}
      term={typed}
      inviting={invite.isPending && invite.variables === p.username}
      onInvite={() => invite.mutate(p.username)}
    />
  );

  return (
    <div className="flex flex-col gap-3 border-t border-border pt-4">
      <label
        htmlFor={inputId}
        className="text-[12px] font-semibold uppercase tracking-[.08em] text-muted"
      >
        Invite friends or players
      </label>
      <div className="relative">
        <SearchIcon />
        <input
          id={inputId}
          type="search"
          value={text}
          onChange={(e) => setText(e.target.value)}
          placeholder="Search your friends or any username"
          autoComplete="off"
          autoCapitalize="none"
          spellCheck={false}
          className="h-11 w-full rounded-[10px] border border-border bg-bg pl-9 pr-3 text-base placeholder:text-[#6b7785] focus:outline-2 focus:outline-offset-1 focus:outline-accent"
        />
      </div>
      {error && <Alert tone="error">{error.message}</Alert>}

      {allFriends.length > 0 && (
        <>
          <span className="text-[13px] font-semibold text-text-2">
            {typed ? 'Friends' : `Your friends · ${allFriends.length}`}
          </span>
          {shownFriends.length > 0 ? (
            <ul
              aria-label="Friends"
              className="flex max-h-64 flex-col overflow-y-auto rounded-xl border border-border bg-bg"
            >
              {shownFriends.map((f) => row(f))}
            </ul>
          ) : (
            <p className="text-[13px] text-muted">None of your friends match “{text.trim()}”.</p>
          )}
        </>
      )}

      {typed && (
        <>
          {allFriends.length > 0 && (
            <span className="text-[13px] font-semibold text-text-2">Other players</span>
          )}
          {results.isError && searching && (
            <Alert tone="error">Couldn't search players. {results.error.message}</Alert>
          )}
          {others.length > 0 && (
            <ul
              aria-label="Players found"
              className="flex flex-col rounded-xl border border-border bg-bg"
            >
              {others.map((p) => row(p))}
            </ul>
          )}
          {!searching && (
            <p className="text-[13px] text-muted">
              Type at least {MIN_LETTERS} letters to search all players.
            </p>
          )}
          {searching && results.isSuccess && !results.isPlaceholderData && others.length === 0 && (
            <p className="text-[13px] text-muted">
              No {allFriends.length > 0 ? 'other ' : ''}player’s name starts with “{term}”.
            </p>
          )}
        </>
      )}

      {sent.data && sent.data.length > 0 && (
        <ul aria-label="Invited" className="flex flex-col gap-1">
          {sent.data.map((s) => (
            <SentRow
              key={s.id}
              invite={s}
              busy={
                (cancel.isPending && cancel.variables === s.id) ||
                (invite.isPending && invite.variables === s.username)
              }
              onCancel={() => cancel.mutate(s.id)}
              onInviteAgain={() => invite.mutate(s.username)}
            />
          ))}
        </ul>
      )}
    </div>
  );
}

function SearchIcon() {
  return (
    <svg
      viewBox="0 0 20 20"
      className="pointer-events-none absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted"
      aria-hidden="true"
    >
      <circle cx="9" cy="9" r="5.5" fill="none" stroke="currentColor" strokeWidth="2" />
      <path d="m13.5 13.5 3 3" stroke="currentColor" strokeWidth="2" strokeLinecap="round" />
    </svg>
  );
}

function PlayerRow({
  player,
  term,
  inviting,
  onInvite,
}: {
  player: InvitablePlayerResponse;
  term: string;
  inviting: boolean;
  onInvite: () => void;
}) {
  // The typed letters, wherever they are in the name (friends match anywhere, others by prefix).
  const at = term ? player.username.toLowerCase().indexOf(term.toLowerCase()) : -1;
  const end = at < 0 ? 0 : at + term.length;
  return (
    <li className="flex min-h-14 items-center gap-3 border-b border-border px-3 py-1.5 last:border-b-0">
      <PresenceAvatar
        avatar={player.avatar}
        username={player.username}
        online={player.online}
        ring="ring-bg"
      />
      <span className="flex min-w-0 flex-1 flex-col">
        <span className="truncate text-[15px] font-medium">
          {at > 0 && player.username.slice(0, at)}
          <strong className="text-accent">{at < 0 ? '' : player.username.slice(at, end)}</strong>
          {player.username.slice(at < 0 ? 0 : end)}
        </span>
        {player.online && <span className="text-[13px] text-success">Online</span>}
      </span>
      {player.member ? (
        <span className="text-[13px] text-muted">At this table</span>
      ) : player.invited ? (
        <span className="text-[13px] text-success">Invited</span>
      ) : (
        <Button
          variant="secondary"
          loading={inviting}
          aria-label={`Invite ${player.username}`}
          onClick={onInvite}
        >
          Invite
        </Button>
      )}
    </li>
  );
}

function SentRow({
  invite,
  busy,
  onCancel,
  onInviteAgain,
}: {
  invite: SentInviteResponse;
  busy: boolean;
  onCancel: () => void;
  onInviteAgain: () => void;
}) {
  const again = invite.status === 'DECLINED' || invite.status === 'EXPIRED';
  return (
    <li className="flex min-h-11 items-center gap-3">
      <Avatar avatar={invite.avatar} username={invite.username} className="size-7" />
      <span className="min-w-0 flex-1 truncate text-[14px]">{invite.username}</span>
      <span className={`text-[13px] ${invite.status === 'JOINED' ? 'text-success' : 'text-muted'}`}>
        {STATUS_LABEL[invite.status]}
      </span>
      {(invite.status === 'WAITING' || again) && (
        <button
          type="button"
          disabled={busy}
          aria-label={`${again ? 'Invite again' : 'Cancel invite to'} ${invite.username}`}
          onClick={again ? onInviteAgain : onCancel}
          className="h-11 rounded-lg px-2 text-[13px] text-text-2 underline hover:text-text disabled:opacity-50"
        >
          {again ? 'Invite again' : 'Cancel'}
        </button>
      )}
    </li>
  );
}

function useDebounced(value: string, ms: number): string {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => {
    const timer = setTimeout(() => setDebounced(value), ms);
    return () => clearTimeout(timer);
  }, [value, ms]);
  return debounced;
}
