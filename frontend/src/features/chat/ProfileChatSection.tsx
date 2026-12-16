import { MutedPlayers } from '@sanath-upadhya/chat';
import { Alert } from '@sanath-upadhya/ui';
import { useMutation } from '@tanstack/react-query';
import { useEffect, useRef } from 'react';
import { useLocation } from 'react-router';
import { useServices } from '../../app/services';
import type { UserResponse } from '../../core/api/types';

/**
 * Profile: show or hide table chat, then `@sanath-upadhya/chat`'s muted players (unmute, or mute
 * someone by username).
 */
export function ProfileChatSection({ me }: { me: UserResponse }) {
  const { api, queryClient } = useServices();
  const save = useMutation({
    mutationFn: api.setShowTableChat,
    onSuccess: (updated) => queryClient.setQueryData(['me'], updated),
  });
  const on = save.isPending ? save.variables : me.showTableChat;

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

      <MutedPlayers />
    </section>
  );
}
