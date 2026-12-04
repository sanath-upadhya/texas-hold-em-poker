import { useMutation, useQuery } from '@tanstack/react-query';
import { useEffect, useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router';
import { useAuth, useServices } from '../../app/services';
import type { Avatar as AvatarKey, UserResponse } from '../../core/api/types';
import { Alert } from '../../ui/Alert';
import { Avatar } from '../../ui/Avatar';
import { AVATAR_ART, AVATAR_GROUPS } from '../../ui/avatars';
import { Button } from '../../ui/Button';
import { ChipIcon } from '../../ui/ChipIcon';
import { formatChips, formatDate } from '../../ui/format';

/** After a successful save, the page goes back to the lobby after this long. */
export const REDIRECT_AFTER_SAVE_MS = 3000;

/** The signed-in player's details, and a picker to change their avatar. */
export function ProfilePage() {
  const { api } = useServices();
  const cachedUser = useAuth((s) => s.user);
  // Same query as the header, so it's fetched once.
  const me = useQuery({ queryKey: ['me'], queryFn: api.me });
  const user = me.data ?? cachedUser;

  return (
    <main className="mx-auto flex w-full max-w-3xl flex-col gap-6 px-4 py-6 md:px-8 md:py-9">
      <h1 className="text-3xl font-bold tracking-tight">Profile</h1>
      {!user && me.isError && (
        <Alert tone="error">Couldn't load your profile. {me.error.message}</Alert>
      )}
      {!user && me.isPending && <p className="text-muted">Loading…</p>}
      {/* Keyed so the picker starts from the saved avatar once the user arrives. */}
      {user && <ProfileContent key={user.id} user={user} />}
    </main>
  );
}

function ProfileContent({ user }: { user: UserResponse }) {
  const { api, queryClient } = useServices();
  const [selected, setSelected] = useState<AvatarKey>(user.avatar);

  const save = useMutation({
    mutationFn: api.updateAvatar,
    // The header reads the same query, so it updates too.
    onSuccess: (updated) => queryClient.setQueryData(['me'], updated),
  });

  const changed = selected !== user.avatar;

  // Saved: show the confirmation briefly, then go back to the lobby. Picking another avatar in the
  // meantime resets the mutation, which cancels the redirect.
  const navigate = useNavigate();
  useEffect(() => {
    if (!save.isSuccess) return;
    const timer = setTimeout(() => navigate('/lobby'), REDIRECT_AFTER_SAVE_MS);
    return () => clearTimeout(timer);
  }, [save.isSuccess, navigate]);

  function onSubmit(event: FormEvent) {
    event.preventDefault();
    if (changed) save.mutate(selected);
  }

  function onPick(avatar: AvatarKey) {
    setSelected(avatar);
    save.reset(); // clear the last "saved"/error message
  }

  return (
    <>
      <section
        aria-label="Your details"
        className="flex flex-col items-center gap-5 rounded-2xl border border-border bg-surface p-5 text-center sm:flex-row sm:text-left md:p-6"
      >
        <Avatar avatar={selected} username={user.username} className="size-24" />
        <div className="flex min-w-0 flex-1 flex-col gap-3">
          <div>
            <h2 className="truncate text-2xl font-bold">{user.username}</h2>
            <p className="text-sm text-muted">Member since {formatDate(user.createdAt)}</p>
          </div>
          <dl className="grid gap-3 text-[15px] sm:grid-cols-2">
            <div className="min-w-0">
              <dt className="text-[13px] uppercase tracking-[.08em] text-muted">Email</dt>
              <dd className="truncate">{user.email}</dd>
            </div>
            <div>
              <dt className="text-[13px] uppercase tracking-[.08em] text-muted">Chip balance</dt>
              <dd className="flex items-center justify-center gap-1.5 font-semibold sm:justify-start">
                <ChipIcon className="size-4 text-accent" />
                {formatChips(user.chipBalance)}
              </dd>
            </div>
          </dl>
        </div>
      </section>

      <form onSubmit={onSubmit} className="flex flex-col gap-5">
        <div>
          <h2 className="text-xl font-semibold">Avatar</h2>
          <p className="text-[15px] text-muted">Pick how other players see you at the table.</p>
        </div>

        {AVATAR_GROUPS.map((group) => (
          <fieldset key={group.label} className="flex flex-col gap-3">
            <legend className="mb-3 text-sm font-semibold text-text-2">{group.label}</legend>
            <div className="grid grid-cols-4 gap-3 sm:grid-cols-8">
              {group.avatars.map((avatar) => (
                <label key={avatar} className="flex cursor-pointer flex-col items-center gap-1.5">
                  <input
                    type="radio"
                    name="avatar"
                    value={avatar}
                    checked={selected === avatar}
                    onChange={() => onPick(avatar)}
                    className="peer sr-only"
                  />
                  <Avatar
                    avatar={avatar}
                    className="size-14 ring-2 ring-transparent ring-offset-2 ring-offset-bg transition-shadow peer-checked:ring-accent peer-focus-visible:outline-2 peer-focus-visible:outline-offset-4 peer-focus-visible:outline-accent hover:ring-border peer-checked:hover:ring-accent"
                  />
                  <span className="text-xs text-muted peer-checked:font-semibold peer-checked:text-text">
                    {AVATAR_ART[avatar].label}
                  </span>
                </label>
              ))}
            </div>
          </fieldset>
        ))}

        {save.isError && (
          <Alert tone="error">Couldn't save your avatar. {save.error.message}</Alert>
        )}
        {save.isSuccess && !changed && (
          <Alert tone="success">Profile saved. Taking you back to the lobby…</Alert>
        )}

        <div className="flex flex-col-reverse gap-3 sm:flex-row sm:justify-end">
          {changed && (
            <Button type="button" variant="ghost" onClick={() => onPick(user.avatar)}>
              Cancel
            </Button>
          )}
          <Button type="submit" disabled={!changed} loading={save.isPending}>
            Save profile
          </Button>
        </div>
      </form>
    </>
  );
}
