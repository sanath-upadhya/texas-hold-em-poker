import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { Alert } from '@sanath-upadhya/ui';
import { useId, useState } from 'react';
import { MuteRow } from './ChatPanel.tsx';
import { useChatConfig } from './config.ts';
import { timeAgo } from './core/lines.ts';
import {
  CHAT_PLAYER_SEARCH_QUERY_KEY,
  useChatMutes,
  useDebouncedValue,
  type ChatMutes,
} from './useChatMutes.ts';

const MIN_LETTERS = 2;
const heading = 'text-[13px] font-semibold uppercase tracking-[.08em] text-muted';

/**
 * The players you muted, with Unmute, and "Mute a player" to find someone by username. For a
 * profile or settings card: put it under your own heading.
 */
export function MutedPlayers() {
  const { words } = useChatConfig();
  const mutes = useChatMutes();
  const [searching, setSearching] = useState(false);
  const muted = mutes.list.data ?? [];
  return (
    <div className="flex flex-col gap-2">
      <div className="flex items-center justify-between gap-3">
        <h3 className={heading}>Muted players · {muted.length}</h3>
        {!searching && (
          <button
            type="button"
            onClick={() => setSearching(true)}
            className="h-11 rounded-[10px] border border-border bg-surface-2 px-3 text-[14px] font-semibold hover:bg-bg"
          >
            Mute a player
          </button>
        )}
      </div>
      {searching && <MuteSearch mutes={mutes} onDone={() => setSearching(false)} />}
      {mutes.list.isError && <Alert tone="error">Couldn't load the players you muted.</Alert>}
      {(mutes.mute.isError || mutes.unmute.isError) && (
        <Alert tone="error">{(mutes.mute.error ?? mutes.unmute.error)?.message}</Alert>
      )}
      {muted.length > 0 ? (
        <ul
          aria-label="Muted players"
          className="flex flex-col rounded-xl border border-border bg-bg"
        >
          {muted.map((m) => (
            <MuteRow
              key={m.username}
              name={m.username}
              avatar={m.avatar}
              muted
              note={`Muted ${timeAgo(m.mutedAt)}`}
              busy={mutes.unmute.isPending && mutes.unmute.variables === m.username}
              onToggle={() => mutes.unmute.mutate(m.username)}
            />
          ))}
        </ul>
      ) : (
        mutes.list.isSuccess && <p className="text-[14px] text-muted">{words.noneMuted}</p>
      )}
      <p className="text-[13px] text-muted">{words.mutedNote}</p>
    </div>
  );
}

function MuteSearch({ mutes, onDone }: { mutes: ChatMutes; onDone: () => void }) {
  const { api } = useChatConfig();
  const inputId = useId();
  const [text, setText] = useState('');
  const term = useDebouncedValue(text.trim(), 250);
  const active = term.length >= MIN_LETTERS;
  const results = useQuery({
    queryKey: [...CHAT_PLAYER_SEARCH_QUERY_KEY, term.toLowerCase()],
    queryFn: () => api.search(term),
    enabled: active,
    placeholderData: keepPreviousData,
    staleTime: 10_000,
  });
  const players = active ? (results.data ?? []) : [];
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
        // oxlint-disable-next-line jsx-a11y/no-autofocus -- opened on purpose by Mute a player
        autoFocus
        className="h-11 w-full rounded-[10px] border border-border bg-surface px-3 text-base placeholder:text-[#6b7785] focus:outline-2 focus:outline-offset-1 focus:outline-accent"
      />
      {results.isError && active && (
        <Alert tone="error">Couldn't search players. {results.error.message}</Alert>
      )}
      {players.length > 0 && (
        <ul
          aria-label="Players found"
          className="flex flex-col rounded-xl border border-border bg-surface"
        >
          {players.map((p) => (
            <MuteRow
              key={p.username}
              name={p.username}
              avatar={p.avatar}
              // The list answers mute/unmute; the search shows it straight away.
              muted={
                mutes.names.has(p.username.toLowerCase()) || (p.muted && !mutes.list.isSuccess)
              }
              busy={
                (mutes.mute.isPending && mutes.mute.variables === p.username) ||
                (mutes.unmute.isPending && mutes.unmute.variables === p.username)
              }
              onToggle={(isMuted) =>
                isMuted ? mutes.unmute.mutate(p.username) : mutes.mute.mutate(p.username)
              }
            />
          ))}
        </ul>
      )}
      {active && results.isSuccess && !results.isPlaceholderData && players.length === 0 && (
        <p className="text-[14px] text-muted">No players start with "{term}".</p>
      )}
      <button
        type="button"
        onClick={onDone}
        className="h-11 self-start rounded-[10px] px-3 text-[14px] font-semibold text-text-2 hover:bg-surface-2"
      >
        Done
      </button>
    </div>
  );
}
