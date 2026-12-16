import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Alert, Button } from '@sanath-upadhya/ui';
import { useEffect, useId, useRef, useState, type ReactNode } from 'react';
import { useLocation } from 'react-router';
import { byPresence, isOnline, timeAgo } from './core/presence.ts';
import type { FoundPlayer, Friend, FriendRequest, FriendsList } from './core/types.ts';
import { useFriendsConfig } from './config.ts';
import { PresenceAvatar, PresenceLine } from './PresenceAvatar.tsx';
import { FRIEND_SEARCH_QUERY_KEY, FRIENDS_QUERY_KEY, useFriends } from './useFriends.ts';

const MIN_LETTERS = 2;
const heading = 'text-[13px] font-semibold uppercase tracking-[.08em] text-muted';

/**
 * The friends card (e.g. on a profile, `id="friends"`): Add friend (search by username), friend
 * requests for you (Accept / Decline), your friends (Remove, after asking), and the requests you
 * sent (Cancel). `top` goes under the title (e.g. an Appear offline switch); `tour` names the card
 * for a guided tour (`data-tour`).
 */
export function FriendsSection({ top, tour }: { top?: ReactNode; tour?: string }) {
  const { api, Avatar } = useFriendsConfig();
  const queryClient = useQueryClient();
  const friends = useFriends();
  const [adding, setAdding] = useState(false);
  const [removing, setRemoving] = useState<string | null>(null);
  const sectionRef = useRef<HTMLElement>(null);
  const { hash } = useLocation();

  // The lobby notice links to /profile#friends: scroll here once the list is in.
  const loaded = friends.isSuccess;
  useEffect(() => {
    if (hash === '#friends' && loaded) sectionRef.current?.scrollIntoView({ block: 'start' });
  }, [hash, loaded]);

  const update = (next?: FriendsList | void) => {
    if (next) queryClient.setQueryData(FRIENDS_QUERY_KEY, next);
    else void queryClient.invalidateQueries({ queryKey: FRIENDS_QUERY_KEY });
    void queryClient.invalidateQueries({ queryKey: FRIEND_SEARCH_QUERY_KEY });
  };
  const accept = useMutation({ mutationFn: api.accept, onSuccess: update });
  const decline = useMutation({ mutationFn: api.decline, onSuccess: update });
  const cancel = useMutation({ mutationFn: api.cancel, onSuccess: update });
  const remove = useMutation({
    mutationFn: api.remove,
    onSuccess: () => {
      setRemoving(null);
      update();
    },
  });
  const error = accept.error ?? decline.error ?? cancel.error ?? remove.error;

  const data = friends.data;
  const list = [...(data?.friends ?? [])].sort(byPresence);
  const onlineCount = list.filter(isOnline).length;
  const received = data?.received ?? [];
  const sent = data?.sent ?? [];

  return (
    <section
      id="friends"
      data-tour={tour}
      ref={sectionRef}
      aria-labelledby="friends-heading"
      className="flex scroll-mt-4 flex-col gap-5 rounded-2xl border border-border bg-surface p-5 md:p-6"
    >
      <div className="flex items-center justify-between gap-3">
        <h2 id="friends-heading" className="text-xl font-semibold">
          Friends {list.length > 0 && <span className="text-muted">· {list.length}</span>}
        </h2>
        {!adding && (
          <Button variant="secondary" onClick={() => setAdding(true)}>
            <PlusIcon /> Add friend
          </Button>
        )}
      </div>

      {top}

      {adding && <AddFriend onDone={() => setAdding(false)} onChanged={update} />}

      {friends.isError && <Alert tone="error">Couldn't load your friends.</Alert>}
      {error && <Alert tone="error">{error.message}</Alert>}

      {received.length > 0 && (
        <div className="flex flex-col gap-2">
          <h3 className={heading}>Requests for you</h3>
          <ul className="flex flex-col gap-2">
            {received.map((r) => (
              <ReceivedRow
                key={r.id}
                request={r}
                accepting={accept.isPending && accept.variables === r.id}
                declining={decline.isPending && decline.variables === r.id}
                onAccept={() => accept.mutate(r.id)}
                onDecline={() => decline.mutate(r.id)}
              />
            ))}
          </ul>
        </div>
      )}

      {list.length > 0 ? (
        <div className="flex flex-col gap-2">
          <h3 className={heading}>
            Your friends
            {onlineCount > 0 && <span className="text-success"> · {onlineCount} online</span>}
          </h3>
          <ul
            aria-label="Your friends"
            className="flex flex-col rounded-xl border border-border bg-bg"
          >
            {list.map((f) =>
              removing === f.username ? (
                <ConfirmRemove
                  key={f.username}
                  friend={f}
                  busy={remove.isPending}
                  onCancel={() => setRemoving(null)}
                  onConfirm={() => remove.mutate(f.username)}
                />
              ) : (
                <FriendRow key={f.username} friend={f} onRemove={() => setRemoving(f.username)} />
              ),
            )}
          </ul>
        </div>
      ) : (
        loaded &&
        !adding && (
          <p className="rounded-xl border border-dashed border-border p-5 text-center text-[15px] text-muted">
            No friends yet. Use <strong className="text-text">Add friend</strong> to find players by
            username and send them a request.
          </p>
        )
      )}

      {sent.length > 0 && (
        <div className="flex flex-col gap-2">
          <h3 className={heading}>Requests you sent</h3>
          <ul aria-label="Requests you sent" className="flex flex-col gap-1">
            {sent.map((s) => (
              <li key={s.id} className="flex min-h-12 items-center gap-3 px-1">
                <Avatar avatar={s.avatar} username={s.username} className="size-7" />
                <span className="min-w-0 flex-1 truncate text-[15px]">{s.username}</span>
                <span className="text-[13px] text-muted">Waiting · {timeAgo(s.sentAt)}</span>
                <Button
                  variant="ghost"
                  aria-label={`Cancel request to ${s.username}`}
                  loading={cancel.isPending && cancel.variables === s.id}
                  onClick={() => cancel.mutate(s.id)}
                >
                  Cancel
                </Button>
              </li>
            ))}
          </ul>
        </div>
      )}
    </section>
  );
}

function AddFriend({
  onDone,
  onChanged,
}: {
  onDone: () => void;
  onChanged: (next: FriendsList) => void;
}) {
  const { api } = useFriendsConfig();
  const inputId = useId();
  const [text, setText] = useState('');
  const term = useDebounced(text.trim(), 250);
  const searching = term.length >= MIN_LETTERS;
  const results = useQuery({
    queryKey: [...FRIEND_SEARCH_QUERY_KEY, term.toLowerCase()],
    queryFn: () => api.search(term),
    enabled: searching,
    placeholderData: keepPreviousData,
    staleTime: 10_000,
  });
  const request = useMutation({ mutationFn: api.request, onSuccess: onChanged });
  const players = searching ? (results.data ?? []) : [];

  return (
    <div className="flex flex-col gap-3 rounded-xl border border-border bg-bg p-4">
      <label htmlFor={inputId} className={heading}>
        Find a player by username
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
        // oxlint-disable-next-line jsx-a11y/no-autofocus -- opened on purpose by Add friend
        autoFocus
        className="h-11 w-full rounded-[10px] border border-border bg-surface px-3 text-base placeholder:text-[#6b7785] focus:outline-2 focus:outline-offset-1 focus:outline-accent"
      />
      {request.error && <Alert tone="error">{request.error.message}</Alert>}
      {results.isError && searching && (
        <Alert tone="error">Couldn't search players. {results.error.message}</Alert>
      )}
      {players.length > 0 && (
        <ul
          aria-label="Players found"
          className="flex flex-col rounded-xl border border-border bg-surface"
        >
          {players.map((p) => (
            <FoundRow
              key={p.username}
              player={p}
              term={term}
              busy={request.isPending && request.variables === p.username}
              onRequest={() => request.mutate(p.username)}
            />
          ))}
        </ul>
      )}
      {searching && results.isSuccess && !results.isPlaceholderData && players.length === 0 && (
        <p className="text-[13px] text-muted">No player’s name starts with “{term}”.</p>
      )}
      <div className="flex justify-end">
        <Button variant="ghost" onClick={onDone}>
          Done
        </Button>
      </div>
    </div>
  );
}

function FoundRow({
  player,
  term,
  busy,
  onRequest,
}: {
  player: FoundPlayer;
  term: string;
  busy: boolean;
  onRequest: () => void;
}) {
  const { Avatar } = useFriendsConfig();
  const matched = player.username.toLowerCase().startsWith(term.toLowerCase()) ? term.length : 0;
  return (
    <li className="flex min-h-14 items-center gap-3 border-b border-border px-3 py-1.5 last:border-b-0">
      <Avatar avatar={player.avatar} username={player.username} />
      <span className="min-w-0 flex-1 truncate text-[15px] font-medium">
        <strong className="text-accent">{player.username.slice(0, matched)}</strong>
        {player.username.slice(matched)}
      </span>
      {player.relation === 'FRIEND' ? (
        <span className="text-[13px] text-muted">Friends</span>
      ) : player.relation === 'REQUEST_SENT' ? (
        <span className="text-[13px] text-success">Request sent</span>
      ) : player.relation === 'REQUEST_RECEIVED' ? (
        <Button
          aria-label={`Accept ${player.username}'s friend request`}
          loading={busy}
          onClick={onRequest}
        >
          Accept
        </Button>
      ) : (
        <Button
          variant="secondary"
          aria-label={`Send friend request to ${player.username}`}
          loading={busy}
          onClick={onRequest}
        >
          Add
        </Button>
      )}
    </li>
  );
}

function ReceivedRow({
  request,
  accepting,
  declining,
  onAccept,
  onDecline,
}: {
  request: FriendRequest;
  accepting: boolean;
  declining: boolean;
  onAccept: () => void;
  onDecline: () => void;
}) {
  const { Avatar } = useFriendsConfig();
  return (
    <li
      aria-label={`Friend request from ${request.username}`}
      className="flex flex-wrap items-center gap-3 rounded-xl border border-accent/50 bg-[color-mix(in_srgb,var(--color-accent)_8%,var(--color-surface))] p-3"
    >
      <Avatar avatar={request.avatar} username={request.username} className="size-10" />
      <div className="flex min-w-0 flex-1 flex-col">
        <span className="truncate text-[15px] font-semibold">{request.username}</span>
        <span className="text-[13px] text-muted">
          Wants to be friends · {timeAgo(request.sentAt)}
        </span>
      </div>
      <div className="flex w-full gap-2 sm:w-auto">
        <Button
          variant="secondary"
          className="flex-1 sm:flex-none"
          loading={declining}
          disabled={accepting}
          onClick={onDecline}
        >
          Decline
        </Button>
        <Button
          className="flex-1 sm:flex-none"
          loading={accepting}
          disabled={declining}
          onClick={onAccept}
        >
          Accept
        </Button>
      </div>
    </li>
  );
}

function FriendRow({ friend, onRemove }: { friend: Friend; onRemove: () => void }) {
  return (
    <li className="flex min-h-14 items-center gap-3 border-b border-border px-3 py-1.5 last:border-b-0">
      <PresenceAvatar
        avatar={friend.avatar}
        username={friend.username}
        online={isOnline(friend)}
        ring="ring-bg"
      />
      <div className="flex min-w-0 flex-1 flex-col">
        <span className="truncate text-[15px] font-medium">{friend.username}</span>
        <PresenceLine presence={friend} />
      </div>
      <Button variant="ghost" aria-label={`Remove ${friend.username}`} onClick={onRemove}>
        Remove
      </Button>
    </li>
  );
}

function ConfirmRemove({
  friend,
  busy,
  onCancel,
  onConfirm,
}: {
  friend: Friend;
  busy: boolean;
  onCancel: () => void;
  onConfirm: () => void;
}) {
  const { Avatar } = useFriendsConfig();
  return (
    <li className="flex flex-col gap-3 border-b border-border bg-danger/5 p-3 last:border-b-0 sm:flex-row sm:items-center">
      <span className="flex flex-1 items-center gap-3">
        <Avatar avatar={friend.avatar} username={friend.username} />
        <span className="text-[15px]">
          Remove <strong>{friend.username}</strong> from your friends? They won't be told.
        </span>
      </span>
      <div className="flex gap-2">
        <Button
          variant="secondary"
          className="flex-1 sm:flex-none"
          disabled={busy}
          onClick={onCancel}
        >
          Cancel
        </Button>
        <Button
          variant="destructive"
          className="flex-1 sm:flex-none"
          loading={busy}
          onClick={onConfirm}
        >
          Remove
        </Button>
      </div>
    </li>
  );
}

function PlusIcon() {
  return (
    <svg viewBox="0 0 20 20" className="size-4" aria-hidden="true">
      <path d="M10 4v12M4 10h12" stroke="currentColor" strokeWidth="2" strokeLinecap="round" />
    </svg>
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
