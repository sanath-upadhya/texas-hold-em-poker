import { useMutation, useQuery } from '@tanstack/react-query';
import { useEffect, useState, type FormEvent } from 'react';
import { Link, useNavigate } from 'react-router';
import { useAuth, useServices } from '../../app/services';
import { isStaff, roleLabel } from '../../core/analytics/analytics';
import { ApiError } from '../../core/api/errors';
import type { Avatar as AvatarKey, UserResponse } from '../../core/api/types';
import { setSignOutNotice } from '../../core/auth/signOutNotice';
import {
  validateChangePassword,
  type ChangePasswordInput,
  type FieldErrors,
} from '../../core/validation';
import { Alert, Button, formatChips, formatDate, TextField } from '@sanath-upadhya/ui';
import { Avatar } from '../../ui/Avatar';
import { AVATAR_ART, AVATAR_GROUPS } from '../../ui/avatars';
import { ChipIcon } from '@sanath-upadhya/playing-cards';
import { ProfileChatSection } from '../chat/ProfileChatSection';
import { FriendsSection } from '@sanath-upadhya/friends';
import { AppearOffline } from '../friends/AppearOffline';
import { InviteFriendsSection } from '../invites/InviteFriendsSection';
import { HelpCard } from '../tour/HelpCard';

/** After a successful save, the page goes back to the lobby after this long. */
export const REDIRECT_AFTER_SAVE_MS = 3000;

/** The signed-in player's details, a picker to change their avatar, and a password change. */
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
      {user && <HelpCard />}
      {user && isStaff(user.role) && <StaffTools admin={user.role === 'ADMIN'} />}
      {user && <DeleteAccountSection chipBalance={user.chipBalance} />}
    </main>
  );
}

/**
 * For analytics staff and admins: the way to Analytics on phones, where it has no tab, and to
 * Admin below `lg`.
 */
function StaffTools({ admin }: { admin: boolean }) {
  return (
    <section
      aria-labelledby="staff-tools-heading"
      className="flex flex-col gap-3 rounded-2xl border border-border bg-surface p-5 sm:flex-row sm:items-center sm:justify-between md:p-6"
    >
      <div className="min-w-0 flex-1">
        <h2 id="staff-tools-heading" className="text-lg font-semibold">
          Staff tools
        </h2>
        <p className="text-[14px] text-muted">
          Sign-ups, active players and hands played across the site.
          {admin && ' Admin: find players, change roles and chips, lock or delete accounts.'}
        </p>
      </div>
      <div className="flex shrink-0 flex-col gap-2 sm:flex-row">
        <Link
          to="/analytics"
          className="inline-flex min-h-11 shrink-0 items-center justify-center rounded-[10px] bg-accent px-5 text-[15px] font-bold text-on-accent hover:bg-accent-hover"
        >
          Open Analytics
        </Link>
        {admin && (
          <Link
            to="/admin"
            className="inline-flex min-h-11 shrink-0 items-center justify-center rounded-[10px] border border-border bg-surface-2 px-5 text-[15px] font-semibold text-text hover:bg-[#2c3a4d]"
          >
            Open Admin
          </Link>
        )}
      </div>
    </section>
  );
}

function ProfileContent({ user }: { user: UserResponse }) {
  const { api, queryClient } = useServices();
  const [selected, setSelected] = useState<AvatarKey>(user.avatar);
  const [changingPassword, setChangingPassword] = useState(false);
  const [passwordChanged, setPasswordChanged] = useState(false);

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
        data-tour="profile-details"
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
            {isStaff(user.role) && (
              <div>
                <dt className="text-[13px] uppercase tracking-[.08em] text-muted">Role</dt>
                <dd className="flex justify-center sm:justify-start">
                  <span className="rounded-md border border-accent/60 px-2 py-0.5 text-[13px] font-semibold text-accent">
                    {roleLabel(user.role)}
                  </span>
                </dd>
              </div>
            )}
          </dl>
          {!changingPassword && (
            <div className="flex flex-col items-center gap-2 sm:items-start">
              <Button
                type="button"
                variant="secondary"
                onClick={() => {
                  setChangingPassword(true);
                  setPasswordChanged(false);
                }}
              >
                Change password
              </Button>
              {passwordChanged && <Alert tone="success">Password changed.</Alert>}
            </div>
          )}
        </div>
      </section>

      {changingPassword && (
        <ChangePasswordForm
          username={user.username}
          onCancel={() => setChangingPassword(false)}
          onChanged={() => {
            setChangingPassword(false);
            setPasswordChanged(true);
          }}
        />
      )}

      <FriendsSection top={<AppearOffline me={user} />} tour="profile-friends" />

      <InviteFriendsSection />

      <ProfileChatSection me={user} />

      <form onSubmit={onSubmit} className="flex flex-col gap-5" data-tour="profile-avatar">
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
          {/* Leaves without saving. */}
          <Button type="button" variant="ghost" onClick={() => navigate('/lobby')}>
            Cancel
          </Button>
          <Button type="submit" disabled={!changed} loading={save.isPending}>
            Save profile
          </Button>
        </div>
      </form>
    </>
  );
}

const EMPTY_PASSWORDS: ChangePasswordInput = {
  currentPassword: '',
  newPassword: '',
  confirmPassword: '',
};

/** Opened from the "Change password" button: current password, then the new one twice. */
function ChangePasswordForm({
  username,
  onCancel,
  onChanged,
}: {
  username: string;
  onCancel: () => void;
  onChanged: () => void;
}) {
  const { api } = useServices();
  const [form, setForm] = useState<ChangePasswordInput>(EMPTY_PASSWORDS);
  const [errors, setErrors] = useState<FieldErrors<ChangePasswordInput>>({});

  const change = useMutation({
    mutationFn: api.changePassword,
    onSuccess: onChanged,
    onError: (error) => {
      if (error instanceof ApiError && error.status === 400) setErrors(error.fieldErrors);
    },
  });

  const update = (field: keyof ChangePasswordInput) => (e: React.ChangeEvent<HTMLInputElement>) => {
    setForm((f) => ({ ...f, [field]: e.target.value }));
    setErrors((errs) => ({ ...errs, [field]: undefined }));
  };

  function onSubmit(event: FormEvent) {
    event.preventDefault();
    const found = validateChangePassword(form);
    setErrors(found);
    if (Object.keys(found).length === 0) {
      change.mutate({ currentPassword: form.currentPassword, newPassword: form.newPassword });
    }
  }

  // Field errors are shown on the fields; anything else (network, 5xx) goes in the banner.
  const handled = change.error instanceof ApiError && change.error.status === 400;
  const formError = change.error && !handled ? change.error.message : undefined;

  return (
    <form
      onSubmit={onSubmit}
      noValidate
      aria-labelledby="change-password-heading"
      className="flex flex-col gap-5 rounded-2xl border border-border bg-surface p-5 md:p-6"
    >
      <div>
        <h2 id="change-password-heading" className="text-xl font-semibold">
          Change password
        </h2>
        <p className="text-[15px] text-muted">Enter your current password, then a new one.</p>
      </div>
      {/* Lets password managers tie the new password to this account. */}
      <input type="text" name="username" autoComplete="username" value={username} hidden readOnly />
      <div className="flex flex-col gap-[18px] sm:max-w-md">
        <TextField
          label="Current password"
          name="currentPassword"
          type="password"
          autoComplete="current-password"
          autoFocus
          value={form.currentPassword}
          onChange={update('currentPassword')}
          error={errors.currentPassword}
        />
        <TextField
          label="New password"
          name="newPassword"
          type="password"
          autoComplete="new-password"
          value={form.newPassword}
          onChange={update('newPassword')}
          hint="At least 8 characters"
          error={errors.newPassword}
        />
        <TextField
          label="Confirm new password"
          name="confirmPassword"
          type="password"
          autoComplete="new-password"
          value={form.confirmPassword}
          onChange={update('confirmPassword')}
          error={errors.confirmPassword}
        />
      </div>
      {formError && <Alert tone="error">Couldn't change your password. {formError}</Alert>}
      <div className="flex flex-col-reverse gap-3 sm:flex-row sm:justify-end">
        <Button type="button" variant="ghost" onClick={onCancel}>
          Cancel
        </Button>
        <Button type="submit" loading={change.isPending}>
          Update password
        </Button>
      </div>
    </form>
  );
}

/**
 * The "Danger zone": opens a confirmation that lists what deleting means and asks for the
 * password. Afterwards the user is signed out and lands on the sign-in page with a notice.
 */
function DeleteAccountSection({ chipBalance }: { chipBalance: number }) {
  const { api, auth, queryClient } = useServices();
  const [open, setOpen] = useState(false);
  const [password, setPassword] = useState('');
  const [passwordError, setPasswordError] = useState<string>();

  const remove = useMutation({
    mutationFn: api.deleteAccount,
    onSuccess: () => {
      // Signing out sends the app to /login, which shows this notice once.
      setSignOutNotice('accountDeleted');
      auth.getState().signOut();
      queryClient.clear();
    },
    onError: (error) => {
      if (error instanceof ApiError && error.status === 400) {
        setPasswordError(error.fieldErrors.password ?? error.message);
      }
    },
  });

  function close() {
    setOpen(false);
    setPassword('');
    setPasswordError(undefined);
    remove.reset();
  }

  function onSubmit(event: FormEvent) {
    event.preventDefault();
    if (password) remove.mutate(password);
  }

  const formError =
    remove.error && !(remove.error instanceof ApiError && remove.error.status === 400)
      ? remove.error.message
      : undefined;

  return (
    <section
      aria-labelledby="delete-account-heading"
      data-tour="profile-delete"
      className="flex flex-col gap-3"
    >
      <p className="text-[13px] font-semibold uppercase tracking-[.08em] text-danger-text">
        Danger zone
      </p>
      <div className="flex flex-col gap-5 rounded-2xl border border-danger/40 bg-danger/5 p-5 md:p-6">
        <div className="flex items-start gap-4">
          <span className="grid size-11 shrink-0 place-items-center rounded-full bg-danger/15 text-danger-text">
            <TrashIcon className="size-5" />
          </span>
          <div className="flex min-w-0 flex-1 flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
            <div>
              <h2 id="delete-account-heading" className="text-lg font-semibold">
                Delete account
              </h2>
              <p className="text-[15px] text-muted">
                Permanently remove your account and your chips.
              </p>
            </div>
            {!open && (
              <Button
                type="button"
                variant="destructive"
                onClick={() => setOpen(true)}
                className="self-start sm:self-auto"
              >
                <TrashIcon className="size-4" />
                Delete account
              </Button>
            )}
          </div>
        </div>
        {open && (
          <form
            className="flex flex-col gap-4"
            onSubmit={onSubmit}
            noValidate
            aria-label="Confirm account deletion"
          >
            <div className="rounded-[10px] border border-border bg-bg/60 p-4 text-[15px]">
              <p className="font-semibold">This can't be undone. If you continue:</p>
              <ul className="mt-2 list-disc space-y-1 pl-5 text-text-2">
                <li>You can't sign in again, and your username and email are removed.</li>
                <li>
                  Your <strong className="text-text">{formatChips(chipBalance)}</strong> play chips
                  are gone. They can't be moved or refunded.
                </li>
                <li>Hands you played stay in other players' history as "Deleted player".</li>
                <li>You can sign up again later with the same email, as a new player.</li>
              </ul>
            </div>
            {formError && <Alert tone="error">{formError}</Alert>}
            <TextField
              label="Enter your password to confirm"
              name="deletePassword"
              type="password"
              autoComplete="current-password"
              autoFocus
              value={password}
              onChange={(e) => {
                setPassword(e.target.value);
                setPasswordError(undefined);
              }}
              error={passwordError}
            />
            <div className="flex flex-col-reverse gap-3 sm:flex-row sm:justify-end">
              <Button type="button" variant="ghost" onClick={close}>
                Keep my account
              </Button>
              <Button
                type="submit"
                variant="destructive"
                disabled={!password}
                loading={remove.isPending}
              >
                <TrashIcon className="size-4" />
                Delete my account
              </Button>
            </div>
          </form>
        )}
      </div>
    </section>
  );
}

function TrashIcon({ className = '' }: { className?: string }) {
  return (
    <svg
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth={2}
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      className={className}
    >
      <path d="M3 6h18M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2m3 0-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6M10 11v6M14 11v6" />
    </svg>
  );
}
