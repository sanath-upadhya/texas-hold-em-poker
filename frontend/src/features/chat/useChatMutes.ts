import { useMutation, useQuery } from '@tanstack/react-query';
import { useEffect, useMemo, useState } from 'react';
import { useServices } from '../../app/services';
import { mutedSet } from '../../core/table/chat';

/** The players you muted in table chat (shared by the table and the profile), and mute/unmute. */
export function useChatMutes(enabled = true) {
  const { api, queryClient } = useServices();
  const list = useQuery({
    queryKey: ['chat-mutes'],
    queryFn: api.chatMutes,
    enabled,
    staleTime: 60_000,
  });
  const onSuccess = (next: Awaited<ReturnType<typeof api.chatMutes>>) =>
    queryClient.setQueryData(['chat-mutes'], next);
  const mute = useMutation({ mutationFn: api.mutePlayer, onSuccess });
  const unmute = useMutation({ mutationFn: api.unmutePlayer, onSuccess });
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
