import { keepPreviousData, useMutation, useQuery } from '@tanstack/react-query';
import { useEffect, useId, useRef, useState } from 'react';
import { useLocation } from 'react-router';
import { useServices } from '../../app/services';
import type { UserResponse } from '../../core/api/types';
import { Alert } from '@sanath-upadhya/ui';
import { sentAgo } from '../private/format';
import { MuteRow } from './TableChat';
import { useChatMutes, useDebouncedValue } from './useChatMutes';

const MIN_LETTERS = 2;
const heading = 'text-[13px] font-semibold uppercase tracking-[.08em] text-muted';

/** Profile: show or hide table chat, the players you muted, and muting someone by username. */
export function ProfileChatSection({ me }: { me: UserResponse }) {
  const { api, queryClient } = useServices();
  const mutes = useChatMutes();
  const [searching, setSearching] = useState(false);
  const save = useMutation({
    mutationFn: api.setShowTableChat,
    onSuccess: (updated) => queryClient.setQueryData(['me'], updated),
  });
  const on = save.isPending ? save.variables : me.showTableChat;
  const muted = mutes.list.data ?? [];

  // Linked from the chat's muted view as /profile#table-chat.
  const sectionRef = useRef<HTMLElement>(null);
  const { hash } = useLocation();
  useEffect(() => {
    if (hash === '#table-chat') sectionRef.current?.scrollIntoView();
  }, [hash]);

  return (
    <section
      id="table-chat"
      data-tour="profile-chat"
      ref={sectionRef}
      aria-labelledby="table-chat-heading"
      className="flex scroll-mt-4 flex-col gap-5 rounded-2xl border border-border bg-surface p-5 md:p-6"
    >
      <h2 id="table-chat-heading" className="text-xl font-semibold">
        Table chat
      </h2>

      <div className="flex items-center gap-3">
        <div className="flex min-w-0 flex-1 flex-col">
          <span className="text-[15px] font-semibold">Show table chat</span>
          <span className="text-[13px] text-muted">
            Off hides the chat and speech bubbles at every table.
          </span>
        </div>
        <button
          type="button"
          role="switch"
          aria-checked={on}
          aria-label="Show table chat"
          disabled={save.isPending}
          onClick={() => save.mutate(!on)}
          className={`relative h-7 w-12 shrink-0 rounded-full transition-colors disabled:opacity-70 ${on ? 'bg-accent' : 'bg-border'}`}
        >
          <span
            className={`absolute top-0.5 size-6 rounded-full bg-white shadow transition-all ${on ? 'left-[22px]' : 'left-0.5'}`}
          />
        </button>
      </div>
      {save.isError && <Alert tone="error">{save.error.message}</Alert>}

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
                note={`Muted ${sentAgo(m.mutedAt)}`}
                busy={mutes.unmute.isPending && mutes.unmute.variables === m.username}
                onToggle={() => mutes.unmute.mutate(m.username)}
              />
            ))}
          </ul>
        ) : (
          mutes.list.isSuccess && (
            <p className="text-[14px] text-muted">
              You haven't muted anyone. Tap a name in a table's chat to mute them.
            </p>
          )
        )}
        <p className="text-[13px] text-muted">
          Their messages and bubbles are hidden for you at every table. They aren't told.
        </p>
      </div>
    </section>
  );
}

function MuteSearch({
  mutes,
  onDone,
}: {
  mutes: ReturnType<typeof useChatMutes>;
  onDone: () => void;
}) {
  const { api } = useServices();
  const inputId = useId();
  const [text, setText] = useState('');
  const term = useDebouncedValue(text.trim(), 250);
  const active = term.length >= MIN_LETTERS;
  const results = useQuery({
    queryKey: ['chat-player-search', term.toLowerCase()],
    queryFn: () => api.searchChatPlayers(term),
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
