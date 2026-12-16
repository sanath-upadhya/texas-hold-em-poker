import { useMutation } from '@tanstack/react-query';
import { useServices } from '../../app/services';
import type { UserResponse } from '../../core/api/types';
import { Alert } from '@sanath-upadhya/ui';
import { PresenceAvatar } from '@sanath-upadhya/friends';

/**
 * At the top of the profile's Friends card: your own status and the Appear offline switch. While
 * it's on, friends see you as offline; you still see them.
 */
export function AppearOffline({ me }: { me: UserResponse }) {
  const { api, queryClient } = useServices();
  const save = useMutation({
    mutationFn: api.setAppearOffline,
    // The lobby's Friends online card reads the same query.
    onSuccess: (updated) => queryClient.setQueryData(['me'], updated),
  });
  const on = save.isPending ? save.variables : me.appearOffline;

  return (
    <div className="flex flex-col gap-2">
      <div className="flex items-center gap-3 rounded-xl border border-border bg-bg p-3">
        <PresenceAvatar
          avatar={me.avatar}
          username={me.username}
          online={!on}
          className="size-9"
          ring="ring-bg"
        />
        <div className="flex min-w-0 flex-1 flex-col">
          <span className="text-[15px] font-medium">{on ? 'Appearing offline' : 'Online'}</span>
          <span className="text-[13px] text-muted">
            {on
              ? 'Friends see you as offline. You still see them.'
              : 'Friends see when you are online and where you play.'}
          </span>
        </div>
        <label className="flex min-h-11 shrink-0 cursor-pointer items-center gap-2">
          <span className="hidden text-[14px] sm:inline">Appear offline</span>
          <button
            type="button"
            role="switch"
            aria-checked={on}
            aria-label="Appear offline"
            disabled={save.isPending}
            onClick={() => save.mutate(!on)}
            className={`relative h-7 w-12 rounded-full transition-colors disabled:opacity-70 ${on ? 'bg-accent' : 'bg-border'}`}
          >
            <span
              className={`absolute top-0.5 size-6 rounded-full bg-white shadow transition-all ${on ? 'left-[22px]' : 'left-0.5'}`}
            />
          </button>
        </label>
      </div>
      {save.isError && <Alert tone="error">{save.error.message}</Alert>}
    </div>
  );
}
