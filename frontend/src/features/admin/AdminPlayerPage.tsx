import { useMutation, useQuery } from '@tanstack/react-query';
import { useState, type FormEvent, type ReactNode } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import { useServices } from '../../app/services';
import {
  chipAmountError,
  chipChangeText,
  formatWhen,
  ROLE_NAMES,
  ROLE_NOTES,
  signedChips,
} from '../../core/admin/admin';
import { ApiError } from '../../core/api/errors';
import type { AdminUserResponse, Role } from '../../core/api/types';
import { Alert } from '../../ui/Alert';
import { Avatar } from '../../ui/Avatar';
import { Button } from '../../ui/Button';
import { Segmented } from '../../ui/FormControls';
import { formatChips, formatDate } from '../../ui/format';
import { TextField } from '../../ui/TextField';
import { sentAgo } from '../private/format';
import { ActionLine } from './AdminPage';
import { RoleBadge, StatusBadge } from './badges';
import { PlayerInvites } from './PlayerInvites';

const card = 'rounded-2xl border border-border bg-surface p-5 md:p-6';
const heading = 'text-[13px] font-semibold uppercase tracking-[.08em] text-muted';

type Panel = 'role' | 'chips' | 'lock' | 'unlock' | 'delete';

/** /admin/users/:username: one player, and what an admin can do to the account. */
export function AdminPlayerPage() {
  const { username = '' } = useParams();
  const { api, queryClient } = useServices();
  const key = ['admin', 'user', username.toLowerCase()];
  const user = useQuery({ queryKey: key, queryFn: () => api.adminUser(username) });
  const [panel, setPanel] = useState<Panel | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  /** After a change: show the new page, say what happened, and refresh the lists. */
  const done = (updated: AdminUserResponse | null, message: string) => {
    if (updated) queryClient.setQueryData(key, updated);
    else void queryClient.invalidateQueries({ queryKey: key });
    void queryClient.invalidateQueries({ queryKey: ['admin', 'users'] });
    void queryClient.invalidateQueries({ queryKey: ['admin', 'actions'] });
    setPanel(null);
    setNotice(message);
  };
  const open = (p: Panel) => {
    setNotice(null);
    setPanel(p);
  };

  return (
    <main className="mx-auto flex w-full max-w-[1040px] flex-1 flex-col gap-5 px-4 py-6 md:py-8">
      <Link
        to="/admin"
        className="min-h-11 w-fit content-center text-[15px] text-text-2 hover:text-text"
      >
        ‹ All players
      </Link>

      {user.isPending && <p className="text-muted">Loading the player…</p>}
      {user.isError && (
        <Alert tone="error">
          {user.error instanceof ApiError && user.error.status === 404
            ? `There's no account called ${username}. It may have been deleted.`
            : user.error.message}
        </Alert>
      )}

      {user.data && (
        <PlayerDetails u={user.data}>
          {notice && (
            <Alert tone="success" onDismiss={() => setNotice(null)}>
              {notice}
            </Alert>
          )}
        </PlayerDetails>
      )}

      {user.data && (
        <section className={`${card} flex flex-col gap-4`} aria-labelledby="actions-heading">
          <h2 id="actions-heading" className="text-lg font-semibold">
            Actions
          </h2>
          {user.data.self ? (
            <p className="text-[14px] text-muted">
              This is your own account. Another admin has to change your role, lock it or delete it.
            </p>
          ) : (
            <div className="flex flex-wrap gap-2.5">
              <Button
                variant="secondary"
                aria-expanded={panel === 'role'}
                onClick={() => open('role')}
              >
                Change role
              </Button>
              <Button
                variant="secondary"
                aria-expanded={panel === 'chips'}
                onClick={() => open('chips')}
              >
                Adjust chips
              </Button>
              {user.data.status === 'LOCKED' ? (
                <Button
                  variant="secondary"
                  aria-expanded={panel === 'unlock'}
                  onClick={() => open('unlock')}
                >
                  Unlock account
                </Button>
              ) : (
                <Button
                  variant="danger"
                  aria-expanded={panel === 'lock'}
                  onClick={() => open('lock')}
                >
                  Lock account
                </Button>
              )}
              <Button
                variant="destructive"
                aria-expanded={panel === 'delete'}
                onClick={() => open('delete')}
              >
                Delete account
              </Button>
            </div>
          )}
          {panel === 'role' && (
            <RolePanel u={user.data} onCancel={() => setPanel(null)} onDone={done} />
          )}
          {panel === 'chips' && (
            <ChipsPanel u={user.data} onCancel={() => setPanel(null)} onDone={done} />
          )}
          {panel === 'lock' && (
            <LockPanel u={user.data} onCancel={() => setPanel(null)} onDone={done} />
          )}
          {panel === 'unlock' && (
            <UnlockPanel u={user.data} onCancel={() => setPanel(null)} onDone={done} />
          )}
          {panel === 'delete' && <DeletePanel u={user.data} onCancel={() => setPanel(null)} />}
        </section>
      )}

      {user.data && <PlayerInvites username={user.data.username} self={user.data.self} />}

      {user.data && <History u={user.data} />}
    </main>
  );
}

function Stat({ label, value, note }: { label: string; value: string; note: string }) {
  return (
    <div className="flex min-w-0 flex-col gap-0.5 rounded-xl border border-border bg-bg/40 p-3">
      <span className="text-[12px] font-semibold uppercase tracking-[.06em] text-muted">
        {label}
      </span>
      <span className="text-xl font-bold tabular-nums">{value}</span>
      <span className="text-[12px] text-muted">{note}</span>
    </div>
  );
}

function PlayerDetails({ u, children }: { u: AdminUserResponse; children: ReactNode }) {
  const seat = u.seats[0];
  const seen = u.lastSeenAt ? `last seen ${sentAgo(u.lastSeenAt)}` : 'never seen';
  return (
    <section className={`${card} flex flex-col gap-4`} aria-labelledby="player-heading">
      {children}
      <div className="flex items-center gap-4">
        <Avatar avatar={u.avatar} username={u.username} className="size-16" />
        <div className="flex min-w-0 flex-col gap-1">
          <h1
            id="player-heading"
            className="flex flex-wrap items-center gap-x-2 gap-y-1 text-2xl font-bold"
          >
            <span className="break-all">{u.username}</span>
            <RoleBadge role={u.role} />
            <StatusBadge status={u.status} />
          </h1>
          <p className="break-all text-[14px] text-text-2">{u.email}</p>
          <p className="text-[13px] text-muted">
            Joined {formatDate(u.createdAt)} · {seen}
            {seat && (
              <>
                {' · '}
                {seat.privateTable ? 'at a private table' : `at ${seat.tableName}`}
              </>
            )}
          </p>
        </div>
      </div>
      {u.status === 'LOCKED' && u.lockedAt && (
        <Alert tone="error">
          Locked on {formatWhen(u.lockedAt)}. They can't sign in until an admin unlocks the account.
        </Alert>
      )}
      <div className="grid grid-cols-2 gap-2.5 md:grid-cols-4">
        <Stat label="Balance" value={formatChips(u.balance)} note="not at a table" />
        <Stat
          label="At tables"
          value={formatChips(u.atTables)}
          note={
            u.seats.length === 0
              ? 'not seated'
              : u.seats.length === 1
                ? '1 seat'
                : `${u.seats.length} seats`
          }
        />
        <Stat label="Hands played" value={formatChips(u.handsPlayed)} note="all time" />
        <Stat label="Net won" value={signedChips(u.netWon)} note="public tables" />
      </div>
    </section>
  );
}

function History({ u }: { u: AdminUserResponse }) {
  return (
    <div className="grid gap-5 lg:grid-cols-2">
      <section className={`${card} flex flex-col gap-3`} aria-labelledby="chips-heading">
        <h2 id="chips-heading" className={heading}>
          Chip history
        </h2>
        {u.chipHistory.length === 0 ? (
          <p className="text-[14px] text-muted">No chip changes yet.</p>
        ) : (
          <ul className="flex flex-col text-[14px]">
            {u.chipHistory.map((c) => (
              <li
                key={c.id}
                className="flex items-start justify-between gap-3 border-b border-border py-2.5 last:border-0"
              >
                <span className="flex min-w-0 flex-col">
                  <span>{chipChangeText(c)}</span>
                  <span className="break-words text-[12px] text-muted">
                    {formatWhen(c.createdAt)}
                    {c.note && ` · “${c.note}”`}
                  </span>
                </span>
                <span
                  className={`shrink-0 font-semibold tabular-nums ${c.amount > 0 ? 'text-success' : 'text-text-2'}`}
                >
                  {signedChips(c.amount)}
                </span>
              </li>
            ))}
          </ul>
        )}
      </section>
      <section className={`${card} flex flex-col gap-3`} aria-labelledby="log-heading">
        <h2 id="log-heading" className={heading}>
          Admin activity on this account
        </h2>
        {u.actions.length === 0 ? (
          <p className="text-[14px] text-muted">No admin changes yet.</p>
        ) : (
          <ul className="flex flex-col text-[14px]">
            {u.actions.map((a) => (
              <li
                key={a.id}
                className="flex flex-col gap-0.5 border-b border-border py-2.5 last:border-0"
              >
                <ActionLine action={a} linkTarget={false} />
                <span className="text-[12px] text-muted">{formatWhen(a.createdAt)}</span>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}

function PanelShell({
  title,
  onSubmit,
  children,
}: {
  title: string;
  onSubmit: (e: FormEvent) => void;
  children: ReactNode;
}) {
  return (
    <form
      noValidate
      onSubmit={onSubmit}
      className="flex flex-col gap-4 rounded-xl border border-border bg-bg/40 p-4 md:p-5"
      aria-label={title}
    >
      <h3 className="text-[16px] font-semibold">{title}</h3>
      {children}
    </form>
  );
}

function Buttons({
  submit,
  variant = 'primary',
  loading,
  disabled,
  onCancel,
}: {
  submit: string;
  variant?: 'primary' | 'destructive';
  loading: boolean;
  disabled?: boolean;
  onCancel: () => void;
}) {
  return (
    <div className="flex flex-wrap gap-2.5">
      <Button type="submit" variant={variant} loading={loading} disabled={disabled}>
        {submit}
      </Button>
      <Button type="button" variant="ghost" onClick={onCancel}>
        Cancel
      </Button>
    </div>
  );
}

/** The form's error from the server: a field's message goes by the field, the rest on top. */
function errorsOf(error: unknown): { form?: string; fields: Record<string, string> } {
  if (!error) return { fields: {} };
  if (error instanceof ApiError) {
    if (Object.keys(error.fieldErrors).length > 0) return { fields: error.fieldErrors };
    return { form: error.message, fields: {} };
  }
  return { form: 'Something went wrong. Try again.', fields: {} };
}

type PanelProps = {
  u: AdminUserResponse;
  onCancel: () => void;
  onDone: (u: AdminUserResponse | null, message: string) => void;
};

function RolePanel({ u, onCancel, onDone }: PanelProps) {
  const { api } = useServices();
  const [role, setRole] = useState<Role>(u.role);
  const [reason, setReason] = useState('');
  const save = useMutation({
    mutationFn: () => api.adminChangeRole(u.username, role, reason),
    onSuccess: () => onDone(null, `${u.username} is now ${ROLE_NAMES[role]}.`),
  });
  const errors = errorsOf(save.error);
  return (
    <PanelShell
      title="Change role"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate();
      }}
    >
      {errors.form && <Alert tone="error">{errors.form}</Alert>}
      <Segmented
        label="Role"
        value={role}
        onChange={setRole}
        options={(Object.keys(ROLE_NAMES) as Role[]).map((id) => ({ id, name: ROLE_NAMES[id] }))}
      />
      <p className="text-[14px] text-text-2">
        {ROLE_NOTES[role]} Applies on their next click, no sign-out needed.
      </p>
      <TextField
        label="Reason (optional)"
        hint="Kept in the activity log."
        maxLength={200}
        value={reason}
        error={errors.fields.reason}
        onChange={(e) => setReason(e.target.value)}
      />
      <Buttons
        submit="Save role"
        loading={save.isPending}
        disabled={role === u.role}
        onCancel={onCancel}
      />
    </PanelShell>
  );
}

function ChipsPanel({ u, onCancel, onDone }: PanelProps) {
  const { api } = useServices();
  const [dir, setDir] = useState<'add' | 'remove'>('add');
  const [amount, setAmount] = useState('');
  const [reason, setReason] = useState('');
  const [checked, setChecked] = useState(false);
  const remove = dir === 'remove';
  const n = Number(amount.replace(/[,\s]/g, '')) || 0;
  const amountError = chipAmountError(amount, remove, u.balance);
  const reasonError = reason.trim() ? null : 'Say why, for the activity log';
  const save = useMutation({
    mutationFn: () => api.adminAdjustChips(u.username, remove ? -n : n, reason.trim()),
    onSuccess: (updated) =>
      onDone(
        updated,
        `${remove ? 'Removed' : 'Added'} ${formatChips(n)} chips ${remove ? 'from' : 'to'} ${u.username}. Their balance is now ${formatChips(updated.balance)}.`,
      ),
  });
  const errors = errorsOf(save.error);
  const after = remove ? u.balance - n : u.balance + n;
  return (
    <PanelShell
      title="Adjust chips"
      onSubmit={(e) => {
        e.preventDefault();
        setChecked(true);
        if (!amountError && !reasonError) save.mutate();
      }}
    >
      {errors.form && <Alert tone="error">{errors.form}</Alert>}
      <Segmented
        label="Add or remove"
        value={dir}
        onChange={setDir}
        options={[
          { id: 'add', name: 'Add' },
          { id: 'remove', name: 'Remove' },
        ]}
      />
      <div className="grid gap-4 md:grid-cols-2">
        <TextField
          label="Amount"
          inputMode="numeric"
          autoComplete="off"
          value={amount}
          error={(checked && amountError) || errors.fields.amount}
          hint={
            n > 0 && !amountError
              ? `Balance ${formatChips(u.balance)} → ${formatChips(after)}`
              : `Balance now ${formatChips(u.balance)}`
          }
          onChange={(e) => setAmount(e.target.value)}
        />
        <TextField
          label="Reason"
          maxLength={200}
          value={reason}
          error={(checked && reasonError) || errors.fields.reason}
          hint="Required. Kept in the activity log and their chip history."
          onChange={(e) => setReason(e.target.value)}
        />
      </div>
      <p className="text-[13px] text-muted">
        Changes the balance only.
        {u.atTables > 0 && ` Chips at tables (${formatChips(u.atTables)}) stay where they are.`}
      </p>
      <Buttons
        submit={
          n > 0
            ? `${remove ? 'Remove' : 'Add'} ${formatChips(n)} chips`
            : remove
              ? 'Remove chips'
              : 'Add chips'
        }
        loading={save.isPending}
        onCancel={onCancel}
      />
    </PanelShell>
  );
}

function LockPanel({ u, onCancel, onDone }: PanelProps) {
  const { api } = useServices();
  const [reason, setReason] = useState('');
  const [checked, setChecked] = useState(false);
  const reasonError = reason.trim() ? null : 'Say why, for the activity log';
  const save = useMutation({
    mutationFn: () => api.adminLock(u.username, reason.trim()),
    onSuccess: (updated) => onDone(updated, `Locked ${u.username}'s account.`),
  });
  const errors = errorsOf(save.error);
  const seat = u.seats[0];
  return (
    <PanelShell
      title={`Lock ${u.username}?`}
      onSubmit={(e) => {
        e.preventDefault();
        setChecked(true);
        if (!reasonError) save.mutate();
      }}
    >
      {errors.form && <Alert tone="error">{errors.form}</Alert>}
      <ul className="flex list-disc flex-col gap-1 pl-5 text-[14px] text-text-2">
        <li>They're signed out at once and can't sign in until an admin unlocks the account.</li>
        {seat && (
          <li>
            They're sat out at {seat.privateTable ? 'their private table' : seat.tableName}; when
            their hand ends, their stack goes back to their balance.
          </li>
        )}
        <li>Chips, hands and friends are kept. Unlocking puts everything back.</li>
      </ul>
      <TextField
        label="Reason"
        maxLength={200}
        value={reason}
        error={(checked && reasonError) || errors.fields.reason}
        hint="Required. Kept in the activity log; the player doesn't see it."
        onChange={(e) => setReason(e.target.value)}
      />
      <Buttons
        submit="Lock account"
        variant="destructive"
        loading={save.isPending}
        onCancel={onCancel}
      />
    </PanelShell>
  );
}

function UnlockPanel({ u, onCancel, onDone }: PanelProps) {
  const { api } = useServices();
  const [reason, setReason] = useState('');
  const save = useMutation({
    mutationFn: () => api.adminUnlock(u.username, reason),
    onSuccess: (updated) =>
      onDone(updated, `Unlocked ${u.username}'s account. They can sign in again.`),
  });
  const errors = errorsOf(save.error);
  return (
    <PanelShell
      title={`Unlock ${u.username}?`}
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate();
      }}
    >
      {errors.form && <Alert tone="error">{errors.form}</Alert>}
      <p className="text-[14px] text-text-2">
        They can sign in again at once, with their chips, hands and friends as they were.
      </p>
      <TextField
        label="Reason (optional)"
        maxLength={200}
        value={reason}
        error={errors.fields.reason}
        hint="Kept in the activity log."
        onChange={(e) => setReason(e.target.value)}
      />
      <Buttons submit="Unlock account" loading={save.isPending} onCancel={onCancel} />
    </PanelShell>
  );
}

function DeletePanel({ u, onCancel }: { u: AdminUserResponse; onCancel: () => void }) {
  const { api, queryClient } = useServices();
  const navigate = useNavigate();
  const [reason, setReason] = useState('');
  const [confirm, setConfirm] = useState('');
  const [checked, setChecked] = useState(false);
  const reasonError = reason.trim() ? null : 'Say why, for the activity log';
  const confirmError =
    confirm.trim().toLowerCase() === u.username.toLowerCase()
      ? null
      : `Type ${u.username} to confirm`;
  const save = useMutation({
    mutationFn: () => api.adminDelete(u.username, reason.trim(), confirm.trim()),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['admin'] });
      navigate('/admin', { state: { deleted: u.username } });
    },
  });
  const errors = errorsOf(save.error);
  const seat = u.seats[0];
  return (
    <PanelShell
      title={`Delete ${u.username}?`}
      onSubmit={(e) => {
        e.preventDefault();
        setChecked(true);
        if (!reasonError && !confirmError) save.mutate();
      }}
    >
      {errors.form && <Alert tone="error">{errors.form}</Alert>}
      <p className="text-[14px] text-text-2">
        This can't be undone. The account is anonymised exactly as when players delete their own:
        they show as “Deleted player” in hands and on the leaderboard, their{' '}
        {formatChips(u.balance + u.atTables)} chips are gone, and their username and email are free
        to sign up again.
        {seat && ' They’re taken off their table when their hand ends.'}
      </p>
      <TextField
        label="Reason"
        maxLength={200}
        value={reason}
        error={(checked && reasonError) || errors.fields.reason}
        hint="Required. Kept in the activity log."
        onChange={(e) => setReason(e.target.value)}
      />
      <TextField
        label={`Type ${u.username} to confirm`}
        autoComplete="off"
        value={confirm}
        error={(checked && confirmError) || errors.fields.confirmUsername}
        onChange={(e) => setConfirm(e.target.value)}
      />
      <Buttons
        submit="Delete account"
        variant="destructive"
        loading={save.isPending}
        onCancel={onCancel}
      />
    </PanelShell>
  );
}
