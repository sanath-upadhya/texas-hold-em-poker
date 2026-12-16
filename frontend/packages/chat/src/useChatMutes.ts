import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useMemo, useState } from 'react';
import { useChatConfig } from './config.ts';
import { mutedSet } from './core/lines.ts';
import type { MutedPlayer } from './core/types.ts';

/** TanStack Query key of the muted list. */
export const CHAT_MUTES_QUERY_KEY = ['chat-mutes'] as const;
/** TanStack Query key prefix of the mute search. */
export const CHAT_PLAYER_SEARCH_QUERY_KEY = ['chat-player-search'] as const;

/** The players you muted (shared by every chat and the profile card), and mute/unmute. */
export function useChatMutes(enabled = true) {
  const { api } = useChatConfig();
  const queryClient = useQueryClient();
  const list = useQuery({
    queryKey: CHAT_MUTES_QUERY_KEY,
    queryFn: api.list,
    enabled,
    staleTime: 60_000,
  });
  const onSuccess = (next: MutedPlayer[]) => queryClient.setQueryData(CHAT_MUTES_QUERY_KEY, next);
  const mute = useMutation({ mutationFn: api.mute, onSuccess });
  const unmute = useMutation({ mutationFn: api.unmute, onSuccess });
  const names = useMemo(() => mutedSet((list.data ?? []).map((m) => m.username)), [list.data]);
  return { list, mute, unmute, names };
}

export type ChatMutes = ReturnType<typeof useChatMutes>;

/** A value that only changes after it stopped changing for `ms`. */
export function useDebouncedValue(value: string, ms: number): string {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => {
    const t = setTimeout(() => setDebounced(value), ms);
    return () => clearTimeout(t);
  }, [value, ms]);
  return debounced;
}
