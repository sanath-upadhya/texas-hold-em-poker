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
import { Button } from '../../ui/Button';

const MIN_LETTERS = 2;
const STATUS_LABEL: Record<SentInviteStatus, string> = {
  WAITING: 'Waiting',
  JOINED: 'Joined',
  DECLINED: 'Declined',
  EXPIRED: 'Expired',
};

/**
 * In the host's invite dialog: find players by the start of their username and invite them (they
 * see it in the lobby), then everyone invited and how each invite stands.
 */
export function InviteByUsername({ tableId }: { tableId: number }) {
  const { api, queryClient } = useServices();
  const inputId = useId();
  const [text, setText] = useState('');
  const term = useDebounced(text.trim(), 250);
  const searching = term.length >= MIN_LETTERS;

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
  const players = searching ? (results.data ?? []) : [];

  return (
    <div className="flex flex-col gap-3 border-t border-border pt-4">
      <label
        htmlFor={inputId}
        className="text-[12px] font-semibold uppercase tracking-[.08em] text-muted"
      >
        Invite by username
      </label>
      <input
        id={inputId}
        type="search"
        value={text}
        onChange={(e) => setText(e.target.value)}
        placeholder={`Type at least ${MIN_LETTERS} letters`}
        autoComplete="off"
        autoCapitalize="none"
        spellCheck={false}
        className="h-11 w-full rounded-[10px] border border-border bg-bg px-3 text-base placeholder:text-[#6b7785] focus:outline-2 focus:outline-offset-1 focus:outline-accent"
      />
      {error && <Alert tone="error">{error.message}</Alert>}
      {results.isError && searching && (
        <Alert tone="error">Couldn't search players. {results.error.message}</Alert>
      )}
      {players.length > 0 && (
        <ul
          aria-label="Players found"
          className="flex flex-col rounded-xl border border-border bg-bg"
        >
          {players.map((p) => (
            <PlayerRow
              key={p.username}
              player={p}
              term={term}
              inviting={invite.isPending && invite.variables === p.username}
              onInvite={() => invite.mutate(p.username)}
            />
          ))}
        </ul>
      )}
      {searching && results.isSuccess && !results.isPlaceholderData && players.length === 0 && (
        <p className="text-[13px] text-muted">No player’s name starts with “{term}”.</p>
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
  const matched = player.username.toLowerCase().startsWith(term.toLowerCase()) ? term.length : 0;
  return (
    <li className="flex min-h-14 items-center gap-3 border-b border-border px-3 py-1.5 last:border-b-0">
      <Avatar avatar={player.avatar} username={player.username} />
      <span className="min-w-0 flex-1 truncate text-[15px] font-medium">
        <strong className="text-accent">{player.username.slice(0, matched)}</strong>
        {player.username.slice(matched)}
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
