import { useEffect, useId, useLayoutEffect, useRef, useState, type FormEvent } from 'react';
import { Link } from 'react-router';
import { useChatConfig } from './config.ts';
import { isMuted } from './core/lines.ts';
import type { ChatLine } from './core/types.ts';
import type { ChatMutes } from './useChatMutes.ts';

/** Shown for a deleted account's messages (chat-starter's name for them). */
const DELETED_NAME = 'Deleted player';

const heading = 'text-[12px] font-semibold uppercase tracking-[.08em] text-muted';

const time = (iso: string) =>
  new Date(iso).toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' });

export interface ChatPanelProps {
  lines: ChatLine[];
  /** Your username: your own lines sit on the right. */
  me: string | undefined;
  /** You can write here; otherwise you only read. */
  canChat: boolean;
  /** From the server; the box allows no more. */
  maxLength: number | null;
  /** The other people here (e.g. at the table), for the muted players view. */
  players: { name: string; avatar: string | null }[];
  mutes: ChatMutes;
  onSend: (text: string) => boolean;
  /** The server refused the last message. */
  error: string | null;
  /** On phones the panel sits in a sheet that closes. */
  onClose?: () => void;
}

/** The chat: a side panel on large screens, and the content of the phone sheet. */
export function ChatPanel(props: ChatPanelProps) {
  const { mutes, onClose } = props;
  const { words } = useChatConfig();
  const [view, setView] = useState<'chat' | 'muted'>('chat');
  const count = mutes.list.data?.length ?? 0;
  return (
    <section
      aria-label={words.title}
      className="flex h-full min-h-0 flex-col rounded-2xl border border-border bg-surface"
    >
      <header className="flex h-14 shrink-0 items-center gap-2 border-b border-border px-3">
        <ChatIcon className="size-4 text-muted" />
        <h2 className="flex-1 truncate text-[14px] font-semibold">
          {view === 'muted' ? 'Muted players' : words.title}
        </h2>
        {view === 'chat' ? (
          <button
            type="button"
            onClick={() => setView('muted')}
            title="Mute or unmute players"
            className="flex h-11 items-center gap-1.5 rounded-full border border-border px-3 text-[13px] font-semibold text-text-2 hover:bg-surface-2"
          >
            <MuteIcon />
            <span>{count > 0 ? `Muted · ${count}` : 'Mute'}</span>
          </button>
        ) : (
          <button
            type="button"
            onClick={() => setView('chat')}
            className="h-11 rounded-[10px] px-3 text-[13px] font-semibold text-accent hover:bg-surface-2"
          >
            Back to chat
          </button>
        )}
        {onClose && (
          <button
            type="button"
            onClick={onClose}
            aria-label="Close chat"
            className="grid size-11 place-items-center rounded-[10px] text-text-2 hover:bg-surface-2"
          >
            <svg
              viewBox="0 0 24 24"
              className="size-5"
              fill="none"
              stroke="currentColor"
              strokeWidth="2"
              strokeLinecap="round"
              aria-hidden="true"
            >
              <path d="M6 6l12 12M18 6 6 18" />
            </svg>
          </button>
        )}
      </header>
      {view === 'muted' ? (
        <MutedView players={props.players} mutes={mutes} />
      ) : (
        <ChatView {...props} onShowMuted={() => setView('muted')} />
      )}
    </section>
  );
}

function ChatView({
  lines,
  me,
  canChat,
  maxLength,
  mutes,
  onSend,
  error,
  onShowMuted,
}: ChatPanelProps & { onShowMuted: () => void }) {
  const { Avatar, words, quickMessages } = useChatConfig();
  const inputId = useId();
  const [text, setText] = useState('');
  const [offline, setOffline] = useState(false);
  const [menuFor, setMenuFor] = useState<number | null>(null);
  const listRef = useRef<HTMLOListElement>(null);
  const stuckToBottom = useRef(true);

  const visible = lines.filter((l) => l.kind === 'notice' || !isMuted(mutes.names, l.username));
  const hidden = lines.filter((l) => l.kind === 'message' && isMuted(mutes.names, l.username));
  const hiddenNames = [...new Set(hidden.map((l) => (l.kind === 'message' ? l.username : '')))];

  // Follow new lines, unless the player scrolled up to read.
  useLayoutEffect(() => {
    const el = listRef.current;
    if (el && stuckToBottom.current) el.scrollTop = el.scrollHeight;
  }, [visible.length]);

  const send = (value: string) => {
    const clean = value.trim();
    if (!clean) return;
    const ok = onSend(clean);
    setOffline(!ok);
    if (ok) setText('');
  };
  const onSubmit = (e: FormEvent) => {
    e.preventDefault();
    send(text);
  };
  const left = maxLength === null ? null : maxLength - [...text].length;

  return (
    <>
      <ol
        ref={listRef}
        aria-label="Messages"
        onScroll={(e) => {
          const el = e.currentTarget;
          stuckToBottom.current = el.scrollHeight - el.scrollTop - el.clientHeight < 40;
        }}
        className="flex min-h-0 flex-1 flex-col gap-2.5 overflow-y-auto px-3 py-3"
      >
        {visible.length === 0 && (
          <li className="m-auto text-center text-[13px] text-muted">
            {canChat ? words.empty : 'No messages yet.'}
          </li>
        )}
        {visible.map((l) => {
          if (l.kind === 'notice') {
            return (
              <li key={l.id} className="text-center text-[12px] text-muted">
                {l.text}
              </li>
            );
          }
          const mine = l.username === me;
          const deleted = l.avatar === null && l.username === DELETED_NAME;
          return (
            <li key={l.id} className={`relative flex gap-2 ${mine ? 'flex-row-reverse' : ''}`}>
              <Avatar avatar={l.avatar} username={l.username} className="size-7 text-[10px]" />
              <div
                className={`flex min-w-0 max-w-[80%] flex-col ${mine ? 'items-end' : 'items-start'}`}
              >
                <div className="flex items-baseline gap-1.5">
                  {mine || deleted ? (
                    <span className="text-[12px] font-semibold text-text-2">
                      {mine ? 'You' : l.username}
                    </span>
                  ) : (
                    <button
                      type="button"
                      onClick={() => setMenuFor(menuFor === l.id ? null : l.id)}
                      aria-expanded={menuFor === l.id}
                      aria-haspopup="menu"
                      className="text-[12px] font-semibold text-text-2 underline-offset-2 hover:underline"
                    >
                      {l.username}
                    </button>
                  )}
                  <span className="text-[11px] text-muted">{time(l.sentAt)}</span>
                </div>
                <p
                  className={`mt-0.5 max-w-full break-words rounded-2xl px-3 py-1.5 text-[14px] leading-snug ${
                    mine ? 'rounded-tr-sm bg-accent/15' : 'rounded-tl-sm bg-surface-2'
                  }`}
                >
                  {l.text}
                </p>
                {menuFor === l.id && (
                  <div
                    role="menu"
                    aria-label={l.username}
                    className="absolute left-9 top-5 z-10 flex w-52 flex-col rounded-xl border border-border bg-bg p-1 shadow-xl"
                  >
                    <button
                      role="menuitem"
                      type="button"
                      disabled={mutes.mute.isPending}
                      onClick={() =>
                        mutes.mute.mutate(l.username, { onSettled: () => setMenuFor(null) })
                      }
                      className="flex min-h-11 items-center rounded-lg px-3 text-left text-[14px] hover:bg-surface-2"
                    >
                      Mute {l.username}
                    </button>
                    <span className="px-3 pb-2 text-[12px] text-muted">{words.muteHint}</span>
                  </div>
                )}
              </div>
            </li>
          );
        })}
        {hidden.length > 0 && (
          <li className="text-center text-[12px] text-muted">
            {hidden.length} {hidden.length === 1 ? 'message' : 'messages'} from{' '}
            {hiddenNames.join(', ')} hidden ·{' '}
            {hiddenNames.length === 1 ? (
              <button
                type="button"
                onClick={() => mutes.unmute.mutate(hiddenNames[0])}
                className="min-h-6 font-semibold text-accent hover:text-accent-hover"
              >
                Unmute
              </button>
            ) : (
              <button
                type="button"
                onClick={onShowMuted}
                className="min-h-6 font-semibold text-accent hover:text-accent-hover"
              >
                Manage
              </button>
            )}
          </li>
        )}
      </ol>
      {(mutes.mute.isError || mutes.unmute.isError) && (
        <p role="alert" className="px-3 pb-2 text-[13px] text-danger-text">
          {(mutes.mute.error ?? mutes.unmute.error)?.message}
        </p>
      )}
      {canChat ? (
        <div className="flex shrink-0 flex-col gap-2 border-t border-border p-3">
          {quickMessages.length > 0 && (
            <div className="flex gap-1.5 overflow-x-auto" role="group" aria-label="Quick messages">
              {quickMessages.map((q) => (
                <button
                  key={q}
                  type="button"
                  onClick={() => send(q)}
                  className="h-9 shrink-0 rounded-full border border-border bg-bg px-3 text-[13px] text-text-2 hover:border-accent hover:text-text"
                >
                  {q}
                </button>
              ))}
            </div>
          )}
          {(error || offline) && (
            <p role="alert" className="text-[13px] text-danger-text">
              {offline ? "You're offline. Reconnecting…" : error}
            </p>
          )}
          <form className="flex items-end gap-2" onSubmit={onSubmit}>
            <label className="sr-only" htmlFor={inputId}>
              {words.placeholder}
            </label>
            <div className="relative min-w-0 flex-1">
              <input
                id={inputId}
                value={text}
                maxLength={maxLength ?? undefined}
                onChange={(e) => setText(e.target.value)}
                placeholder={words.placeholder}
                autoComplete="off"
                enterKeyHint="send"
                className="h-11 w-full rounded-[10px] border border-border bg-bg px-3 text-base outline-none placeholder:text-[#6b7785] focus:border-accent md:text-[14px]"
              />
              {left !== null && maxLength !== null && left <= Math.ceil(maxLength / 5) && (
                <span className="absolute -top-5 right-1 text-[11px] text-muted" aria-live="polite">
                  {left} left
                </span>
              )}
            </div>
            <button
              type="submit"
              disabled={!text.trim()}
              className="h-11 rounded-[10px] bg-accent px-4 text-[14px] font-bold text-on-accent hover:bg-accent-hover disabled:opacity-50"
            >
              Send
            </button>
          </form>
        </div>
      ) : (
        <p className="shrink-0 border-t border-border p-3 text-center text-[13px] text-muted">
          {words.readOnly}
        </p>
      )}
    </>
  );
}

/** Inside the chat: everyone here with Mute or Unmute, then muted players elsewhere. */
function MutedView({ players, mutes }: { players: ChatPanelProps['players']; mutes: ChatMutes }) {
  const { words, mutesPath } = useChatConfig();
  const here = new Set(players.map((p) => p.name.toLowerCase()));
  const elsewhere = (mutes.list.data ?? []).filter((m) => !here.has(m.username.toLowerCase()));
  const busy = (name: string) =>
    (mutes.mute.isPending && mutes.mute.variables === name) ||
    (mutes.unmute.isPending && mutes.unmute.variables === name);
  return (
    <div className="flex min-h-0 flex-1 flex-col gap-4 overflow-y-auto p-3">
      <p className="text-[13px] text-muted">{words.mutedIntro}</p>
      {(mutes.mute.isError || mutes.unmute.isError) && (
        <p role="alert" className="text-[13px] text-danger-text">
          {(mutes.mute.error ?? mutes.unmute.error)?.message}
        </p>
      )}
      <div className="flex flex-col gap-2">
        <h3 className={heading}>{words.here}</h3>
        {players.length === 0 ? (
          <p className="text-[13px] text-muted">{words.nobodyHere}</p>
        ) : (
          <ul
            aria-label={words.here}
            className="flex flex-col rounded-xl border border-border bg-bg"
          >
            {players.map((p) => (
              <MuteRow
                key={p.name}
                name={p.name}
                avatar={p.avatar}
                muted={isMuted(mutes.names, p.name)}
                busy={busy(p.name)}
                onToggle={(muted) =>
                  muted ? mutes.unmute.mutate(p.name) : mutes.mute.mutate(p.name)
                }
              />
            ))}
          </ul>
        )}
      </div>
      {elsewhere.length > 0 && (
        <div className="flex flex-col gap-2">
          <h3 className={heading}>Also muted</h3>
          <ul
            aria-label="Also muted"
            className="flex flex-col rounded-xl border border-border bg-bg"
          >
            {elsewhere.map((m) => (
              <MuteRow
                key={m.username}
                name={m.username}
                avatar={m.avatar}
                muted
                busy={busy(m.username)}
                onToggle={() => mutes.unmute.mutate(m.username)}
              />
            ))}
          </ul>
        </div>
      )}
      <p className="text-[12px] text-muted">
        Manage everyone you've muted in your{' '}
        <Link to={mutesPath} className="font-semibold text-accent hover:text-accent-hover">
          profile
        </Link>
        .
      </p>
    </div>
  );
}

/** A player with a Mute or Unmute button (the chat's muted view and the profile card). */
export function MuteRow({
  name,
  avatar,
  muted,
  note,
  busy,
  onToggle,
}: {
  name: string;
  avatar: string | null;
  muted: boolean;
  note?: string;
  busy: boolean;
  onToggle: (muted: boolean) => void;
}) {
  const { Avatar } = useChatConfig();
  return (
    <li className="flex min-h-14 items-center gap-3 border-b border-border px-3 py-1.5 last:border-b-0">
      <Avatar avatar={avatar} username={name} className="size-8 text-[11px]" />
      <div className="flex min-w-0 flex-1 flex-col">
        <span className="truncate text-[14px] font-semibold">{name}</span>
        {(note ?? muted) && <span className="text-[12px] text-muted">{note ?? 'Muted'}</span>}
      </div>
      <button
        type="button"
        disabled={busy}
        onClick={() => onToggle(muted)}
        aria-label={`${muted ? 'Unmute' : 'Mute'} ${name}`}
        className={`h-11 shrink-0 rounded-[10px] border px-3 text-[13px] font-semibold disabled:opacity-50 ${
          muted
            ? 'border-accent/60 text-accent hover:bg-accent/10'
            : 'border-border text-text-2 hover:bg-surface-2'
        }`}
      >
        {muted ? 'Unmute' : 'Mute'}
      </button>
    </li>
  );
}

/**
 * Phones: one line with the latest message and the unread count; tap to open the chat (hidden
 * from `lg` up, where the panel shows). `tour` names it for a guided tour (`data-tour`).
 */
export function ChatStrip({
  last,
  unread,
  onOpen,
  tour,
}: {
  last: { name: string; text: string } | null;
  unread: number;
  onOpen: () => void;
  tour?: string;
}) {
  const { words } = useChatConfig();
  const label = words.title.toLowerCase();
  return (
    <button
      type="button"
      onClick={onOpen}
      data-tour={tour}
      aria-label={unread > 0 ? `Open ${label}, ${unread} new` : `Open ${label}`}
      className="flex min-h-11 w-full items-center gap-2 rounded-xl border border-border bg-surface px-3 py-2 text-left lg:hidden"
    >
      <ChatIcon className="size-4 shrink-0 text-muted" />
      <span className="min-w-0 flex-1 truncate text-[13px]">
        {last ? (
          <>
            <span className="font-semibold text-text-2">{last.name}:</span> {last.text}
          </>
        ) : (
          <span className="text-muted">{words.title}</span>
        )}
      </span>
      {unread > 0 && (
        <span
          className="grid h-5 min-w-5 place-items-center rounded-full bg-accent px-1.5 text-[11px] font-bold text-on-accent"
          aria-hidden="true"
        >
          {unread}
        </span>
      )}
    </button>
  );
}

/** Phones: the chat as a sheet over the page (below `lg`). */
export function ChatSheet(props: ChatPanelProps & { onClose: () => void }) {
  const { onClose } = props;
  const { words } = useChatConfig();
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && onClose();
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose]);
  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label={words.title}
      className="fixed inset-0 z-40 flex flex-col justify-end bg-black/50 lg:hidden"
      onClick={(e) => e.target === e.currentTarget && onClose()}
    >
      <div className="h-[72dvh] p-2 pb-[max(.5rem,env(safe-area-inset-bottom))]">
        <ChatPanel {...props} />
      </div>
    </div>
  );
}

/**
 * A short speech bubble over a player (put it in a `relative` box) after they chat (`bubbles`).
 * `x` is their position (0 to 100) across the area, so bubbles near an edge open inwards.
 */
export function SpeechBubble({ text, x }: { text: string; x: number }) {
  const pos =
    x < 30
      ? 'left-0 rounded-bl-sm'
      : x > 70
        ? 'right-0 rounded-br-sm'
        : 'left-1/2 -translate-x-1/2 rounded-bl-sm';
  return (
    <span
      className={`pointer-events-none absolute bottom-full z-10 mb-1 w-max max-w-[130px] rounded-xl bg-white px-2.5 py-1 text-[12px] font-medium leading-snug text-[#111827] shadow-lg md:max-w-[190px] md:text-[13px] ${pos}`}
    >
      <span className="line-clamp-2 break-words">{text}</span>
    </span>
  );
}

function ChatIcon({ className = 'size-5' }: { className?: string }) {
  return (
    <svg
      viewBox="0 0 24 24"
      className={className}
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      <path d="M21 12a8 8 0 0 1-11.6 7.1L4 20l1-4.6A8 8 0 1 1 21 12Z" />
    </svg>
  );
}

function MuteIcon() {
  return (
    <svg
      viewBox="0 0 24 24"
      className="size-4"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      <path d="M21 12a8 8 0 0 1-11.6 7.1L4 20l1-4.6A8 8 0 0 1 17.7 5.6" />
      <path d="M4 4l16 16" />
    </svg>
  );
}
