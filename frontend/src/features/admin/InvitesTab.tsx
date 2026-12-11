import { useMutation, useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { Link } from 'react-router';
import { useServices } from '../../app/services';
import { formatWhen } from '../../core/admin/admin';
import { allowedText, heldReasonText } from '../../core/admin/invites';
import { ApiError } from '../../core/api/errors';
import type { AdminInvitesResponse, HeldInviteResponse } from '../../core/api/types';
import { Alert } from '../../ui/Alert';
import { Button } from '../../ui/Button';
import { formatChips } from '../../ui/format';
import { TextField } from '../../ui/TextField';

const card = 'rounded-2xl border border-border bg-surface p-5 md:p-6';
const heading = 'text-[13px] font-semibold uppercase tracking-[.08em] text-muted';

function PlayerLink({ name }: { name: string }) {
  if (name === 'Deleted player') return <span className="font-semibold">{name}</span>;
  return (
    <Link
      to={`/admin/users/${encodeURIComponent(name)}`}
      className="font-semibold text-accent hover:underline"
    >
      {name}
    </Link>
  );
}

/**
 * Admin › Invites: held invite bonuses to allow or deny, this month's top inviters, and invite
 * codes paused for bringing too many sign-ups at once.
 */
export function InvitesTab() {
  const { api, queryClient } = useServices();
  const key = ['admin', 'invites'];
  const invites = useQuery({ queryKey: key, queryFn: () => api.adminInvites() });
  const [notice, setNotice] = useState<string | null>(null);

  const done = (updated: AdminInvitesResponse, message: string) => {
    queryClient.setQueryData(key, updated);
    void queryClient.invalidateQueries({ queryKey: ['admin', 'actions'] });
    void queryClient.invalidateQueries({ queryKey: ['admin', 'player-invites'] });
    setNotice(message);
  };

  if (invites.isPending) return <p className="text-muted">Loading invites…</p>;
  if (invites.isError) return <Alert tone="error">{invites.error.message}</Alert>;
  const data = invites.data;

  return (
    <div className="flex flex-col gap-5">
      <p className="text-[14px] text-muted">
        {data.bonusChips > 0
          ? `Inviters get ${formatChips(data.bonusChips)} chips once their new player has played ${data.handsNeeded} hands, at most ${data.monthlyCap} a month. A code that brings ${data.codePauseSignUps} sign-ups in a day is paused.`
          : `Invite bonuses are off: invites still make friends but pay nothing. A code that brings ${data.codePauseSignUps} sign-ups in a day is paused.`}
      </p>
      {notice && (
        <Alert tone="success" onDismiss={() => setNotice(null)}>
          {notice}
        </Alert>
      )}

      <section className={`${card} flex flex-col gap-3`} aria-labelledby="held-heading">
        <h2 id="held-heading" className="text-lg font-semibold">
          Held bonuses{data.held.length > 0 && ` (${data.held.length})`}
        </h2>
        {data.held.length === 0 ? (
          <p className="text-[14px] text-muted">
            Nothing held. Bonuses are held when a new player signs up from the inviter's own
            address, or several invite sign-ups come from one address.
          </p>
        ) : (
          <ul className="flex flex-col">
            {data.held.map((h) => (
              <HeldRow
                key={h.id}
                held={h}
                handsNeeded={data.handsNeeded}
                bonusChips={data.bonusChips}
                onDone={done}
              />
            ))}
          </ul>
        )}
      </section>

      <div className="grid gap-5 lg:grid-cols-2">
        <section className={`${card} flex flex-col gap-3`} aria-labelledby="top-heading">
          <h2 id="top-heading" className={heading}>
            Top inviters this month
          </h2>
          {data.topInviters.length === 0 ? (
            <p className="text-[14px] text-muted">
              No one has signed up through an invite yet this month.
            </p>
          ) : (
            <table className="w-full text-[14px]">
              <thead className="text-left text-[12px] uppercase tracking-[.06em] text-muted">
                <tr>
                  <th scope="col" className="py-2 font-semibold">
                    Player
                  </th>
                  <th scope="col" className="py-2 text-right font-semibold">
                    Sign-ups
                  </th>
                  <th scope="col" className="py-2 text-right font-semibold">
                    Paid
                  </th>
                  <th scope="col" className="py-2 text-right font-semibold">
                    Chips
                  </th>
                </tr>
              </thead>
              <tbody>
                {data.topInviters.map((t) => (
                  <tr key={t.username} className="border-t border-border">
                    <td className="max-w-0 truncate py-2.5 pr-2">
                      <PlayerLink name={t.username} />
                    </td>
                    <td className="py-2.5 text-right tabular-nums">{formatChips(t.signUps)}</td>
                    <td className="py-2.5 text-right tabular-nums">{formatChips(t.paid)}</td>
                    <td className="py-2.5 text-right tabular-nums">{formatChips(t.chips)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </section>

        <section className={`${card} flex flex-col gap-3`} aria-labelledby="paused-heading">
          <h2 id="paused-heading" className={heading}>
            Paused invite codes
          </h2>
          {data.pausedCodes.length === 0 ? (
            <p className="text-[14px] text-muted">No invite codes are paused.</p>
          ) : (
            <ul className="flex flex-col text-[14px]">
              {data.pausedCodes.map((p) => (
                <li
                  key={p.username}
                  className="flex items-center justify-between gap-3 border-b border-border py-2.5 last:border-0"
                >
                  <span className="flex min-w-0 flex-col">
                    <PlayerLink name={p.username} />
                    <span className="text-[12px] text-muted">
                      Paused {formatWhen(p.pausedAt)} after {formatChips(p.signUps)} sign-ups
                    </span>
                  </span>
                  <Link
                    to={`/admin/users/${encodeURIComponent(p.username)}#invites`}
                    className="min-h-11 shrink-0 content-center rounded-[10px] border border-border bg-surface-2 px-4 text-[14px] font-semibold hover:bg-[#2c3a4d]"
                  >
                    Review
                  </Link>
                </li>
              ))}
            </ul>
          )}
        </section>
      </div>
    </div>
  );
}

function errorText(error: unknown): string | null {
  if (!error) return null;
  return error instanceof ApiError ? error.message : 'Something went wrong. Try again.';
}

/** A held bonus: who, why, hands so far, and Allow or Deny (deny needs a reason). */
function HeldRow({
  held: h,
  handsNeeded,
  bonusChips,
  onDone,
}: {
  held: HeldInviteResponse;
  handsNeeded: number;
  bonusChips: number;
  onDone: (updated: AdminInvitesResponse, message: string) => void;
}) {
  const { api } = useServices();
  const [mode, setMode] = useState<'allow' | 'deny' | null>(null);
  const [reason, setReason] = useState('');
  const [checked, setChecked] = useState(false);
  const allow = useMutation({
    mutationFn: () => api.adminAllowInvite(h.id, reason),
    onSuccess: (result) => onDone(result.invites, allowedText(result.state, h.inviter, h.player)),
  });
  const deny = useMutation({
    mutationFn: () => api.adminDenyInvite(h.id, reason),
    onSuccess: (updated) =>
      onDone(updated, `Denied the bonus for ${h.inviter} inviting ${h.player}.`),
  });
  const reasonError = mode === 'deny' && !reason.trim() ? 'Say why, for the activity log' : null;
  const error = errorText(allow.error ?? deny.error);

  return (
    <li className="flex flex-col gap-3 border-b border-border py-3.5 last:border-0">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
        <div className="flex min-w-0 flex-col gap-0.5 text-[15px]">
          <span>
            <PlayerLink name={h.inviter} /> <span className="text-text-2">invited</span>{' '}
            <PlayerLink name={h.player} />
            {h.table && <span className="text-text-2"> to a private table</span>}
          </span>
          <span className="text-[13px] text-text-2">{heldReasonText(h.reason)}</span>
          <span className="text-[12px] text-muted">
            Joined {formatWhen(h.joinedAt)} · {h.hands} of {handsNeeded} hands played
          </span>
        </div>
        {h.self ? (
          <p className="text-[13px] text-muted sm:max-w-[220px] sm:text-right">
            Your own invite: another admin decides it.
          </p>
        ) : (
          mode === null && (
            <div className="flex shrink-0 gap-2">
              <Button variant="secondary" onClick={() => setMode('allow')}>
                Allow
              </Button>
              <Button variant="danger" onClick={() => setMode('deny')}>
                Deny
              </Button>
            </div>
          )
        )}
      </div>
      {mode !== null && (
        <form
          noValidate
          aria-label={
            mode === 'allow'
              ? `Allow ${h.player}'s invite bonus`
              : `Deny ${h.player}'s invite bonus`
          }
          className="flex flex-col gap-3 rounded-xl border border-border bg-bg/40 p-4"
          onSubmit={(e) => {
            e.preventDefault();
            setChecked(true);
            if (mode === 'allow') allow.mutate();
            else if (!reasonError) deny.mutate();
          }}
        >
          {error && <Alert tone="error">{error}</Alert>}
          <p className="text-[14px] text-text-2">
            {mode === 'allow'
              ? h.hands >= handsNeeded
                ? `${h.inviter} gets ${formatChips(bonusChips)} chips now (the monthly limit still applies).`
                : `${h.inviter} gets ${formatChips(bonusChips)} chips once ${h.player} has played ${handsNeeded} hands.`
              : `${h.inviter} won't get a bonus for ${h.player}. They stay friends, and ${h.inviter} sees "No bonus".`}
          </p>
          <TextField
            label={mode === 'allow' ? 'Reason (optional)' : 'Reason'}
            maxLength={200}
            value={reason}
            error={(checked && reasonError) || undefined}
            hint={
              mode === 'allow'
                ? 'Kept in the activity log.'
                : 'Required. Kept in the activity log; the player doesn’t see it.'
            }
            onChange={(e) => setReason(e.target.value)}
          />
          <div className="flex flex-wrap gap-2.5">
            <Button
              type="submit"
              variant={mode === 'allow' ? 'primary' : 'destructive'}
              loading={allow.isPending || deny.isPending}
            >
              {mode === 'allow' ? 'Allow bonus' : 'Deny bonus'}
            </Button>
            <Button
              type="button"
              variant="ghost"
              onClick={() => {
                setMode(null);
                setReason('');
                setChecked(false);
                allow.reset();
                deny.reset();
              }}
            >
              Cancel
            </Button>
          </div>
        </form>
      )}
    </li>
  );
}
