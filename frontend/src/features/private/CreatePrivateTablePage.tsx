import { useMutation, useQuery } from '@tanstack/react-query';
import { useState, type FormEvent } from 'react';
import { Link, useNavigate } from 'react-router';
import { useAuth, useServices } from '../../app/services';
import { ApiError } from '../../core/api/errors';
import type { PrivateTableOptionsResponse, PrivateTableResponse } from '../../core/api/types';
import { Alert } from '../../ui/Alert';
import { Button } from '../../ui/Button';
import { ChipIcon } from '../../ui/ChipIcon';
import { Field, Segmented, StepButton } from '../../ui/FormControls';
import { TextField } from '../../ui/TextField';
import { formatChips } from '../../ui/format';
import { FeltIcon, LockIcon, PrivateBadge } from './parts';

const NAME_MAX = 40;

/** /private/new: open a private table and go to it, with its invite ready to share. */
export function CreatePrivateTablePage() {
  const { api } = useServices();
  const options = useQuery({
    queryKey: ['private-table-options'],
    queryFn: api.privateTableOptions,
    staleTime: Infinity,
  });
  const mine = useQuery({ queryKey: ['private-tables'], queryFn: api.privateTables });
  const hosted = mine.data?.find((t) => t.host);

  return (
    <main className="mx-auto flex w-full max-w-5xl flex-col gap-7 px-4 py-6 md:px-14 md:py-9">
      <div className="flex flex-col gap-1.5">
        <Link
          to="/lobby"
          className="inline-flex min-h-11 w-fit items-center text-[14px] font-semibold text-accent hover:text-accent-hover"
        >
          ← Lobby
        </Link>
        <h1 className="text-3xl font-bold tracking-tight">Create a private table</h1>
        <p className="text-[15px] text-muted">
          You get an invite link to send your friends. Only people with the link can sit down.
        </p>
      </div>

      {(options.isPending || mine.isPending) && <p className="text-muted">Loading…</p>}
      {options.isError && (
        <Alert tone="error">Couldn't load the table settings. {options.error.message}</Alert>
      )}
      {hosted && <AlreadyHosting table={hosted} />}
      {options.data && mine.data && !hosted && <Setup options={options.data} />}
    </main>
  );
}

function AlreadyHosting({ table }: { table: PrivateTableResponse }) {
  return (
    <div
      role="status"
      className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-accent/50 bg-accent/10 px-4 py-3"
    >
      <span className="text-[15px]">
        You already have a private table open, {table.name}. Close it to open another.
      </span>
      <Link
        to={`/tables/${table.id}`}
        className="inline-flex min-h-11 items-center rounded-[10px] bg-accent px-4 text-[15px] font-bold text-on-accent hover:bg-accent-hover"
      >
        Go to your table
      </Link>
    </div>
  );
}

function Setup({ options }: { options: PrivateTableOptionsResponse }) {
  const { api, queryClient } = useServices();
  const navigate = useNavigate();
  const cachedUser = useAuth((s) => s.user);
  const me = useQuery({ queryKey: ['me'], queryFn: api.me });
  const user = me.data ?? cachedUser;

  const firstLevel = options.blinds[1] ?? options.blinds[0];
  const [name, setName] = useState(user ? `${user.username}'s table` : '');
  const [levelId, setLevelId] = useState(firstLevel?.levelId ?? '');
  const [seats, setSeats] = useState(
    Math.min(options.maxSeats, Math.max(options.minSeats, firstLevel?.seats ?? options.maxSeats)),
  );
  const [speed, setSpeed] = useState(options.speeds[0]?.id ?? '');
  const [nameError, setNameError] = useState<string | undefined>();
  const blinds = options.blinds.find((b) => b.levelId === levelId);
  const clock = options.speeds.find((s) => s.id === speed);

  const create = useMutation({
    mutationFn: () => api.createPrivateTable({ name: name.trim(), levelId, seats, speed }),
    onSuccess: (table) => {
      void queryClient.invalidateQueries({ queryKey: ['private-tables'] });
      void queryClient.invalidateQueries({ queryKey: ['tables'] });
      // The table page opens the invite so the host can share it straight away.
      void navigate(`/tables/${table.id}`, { state: { invite: true } });
    },
  });
  const serverNameError =
    create.error instanceof ApiError ? create.error.fieldErrors.name : undefined;

  function onSubmit(event: FormEvent) {
    event.preventDefault();
    const trimmed = name.trim();
    if (!trimmed) return setNameError('Give your table a name');
    if (trimmed.length > NAME_MAX) return setNameError(`Keep it to ${NAME_MAX} characters`);
    setNameError(undefined);
    create.mutate();
  }

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-7">
      <div className="grid gap-6 md:grid-cols-2">
        <div className="flex flex-col gap-6">
          <TextField
            label="Table name"
            value={name}
            maxLength={NAME_MAX}
            autoComplete="off"
            error={nameError ?? serverNameError}
            onChange={(e) => setName(e.target.value)}
          />
          <Field
            label="Blinds"
            hint={
              blinds &&
              `Buy-in ${formatChips(blinds.minBuyIn)}–${formatChips(blinds.maxBuyIn)}, from each player's chip balance`
            }
          >
            <Segmented
              label="Blinds"
              options={options.blinds.map((b) => ({
                id: b.levelId,
                name: `${formatChips(b.smallBlind)}/${formatChips(b.bigBlind)}`,
              }))}
              value={levelId}
              onChange={setLevelId}
            />
          </Field>
          <Field label="Seats" hint={`${options.minSeats} to ${options.maxSeats} players`}>
            <div className="inline-flex items-center gap-2">
              <StepButton
                label="Fewer seats"
                disabled={seats <= options.minSeats}
                onClick={() => setSeats(seats - 1)}
              >
                −
              </StepButton>
              <output aria-live="polite" className="w-12 text-center text-2xl font-bold">
                {seats}
              </output>
              <StepButton
                label="More seats"
                disabled={seats >= options.maxSeats}
                onClick={() => setSeats(seats + 1)}
              >
                +
              </StepButton>
            </div>
          </Field>
          <Field
            label="Clock"
            hint={
              clock &&
              (clock.actionSeconds === 0
                ? 'No clock: take as long as you like'
                : `${clock.actionSeconds} s per move · ${clock.timeBankSeconds} s time bank`)
            }
          >
            <Segmented
              label="Clock"
              options={options.speeds.map((s) => ({ id: s.id, name: s.name }))}
              value={speed}
              onChange={setSpeed}
            />
          </Field>
        </div>

        <section
          aria-labelledby="summary-heading"
          className="flex flex-col gap-4 self-start rounded-2xl border border-border bg-surface p-4"
        >
          <h2
            id="summary-heading"
            className="text-[13px] font-semibold uppercase tracking-[.08em] text-muted"
          >
            Your table
          </h2>
          <div className="flex items-center gap-3.5">
            <FeltIcon className="size-14" />
            <div className="flex min-w-0 flex-col gap-0.5">
              <div className="flex min-w-0 items-center gap-2">
                <span className="truncate text-lg font-bold">{name.trim() || 'Your table'}</span>
                <PrivateBadge />
              </div>
              {blinds && clock && (
                <span className="text-[13px] text-muted">
                  Blinds {formatChips(blinds.smallBlind)}/{formatChips(blinds.bigBlind)} · {seats}{' '}
                  seats · {clock.name}
                </span>
              )}
            </div>
          </div>
          <ul className="flex flex-col gap-2 text-[14px] text-text-2">
            <li className="flex gap-2">
              <ChipIcon className="mt-0.5 size-4 shrink-0 text-accent" />
              <span>
                Real chips, like the public tables.
                {user && <> You have {formatChips(user.chipBalance)} to play with.</>}
              </span>
            </li>
            <li className="flex gap-2">
              <span
                className="mt-0.5 size-4 shrink-0 text-center leading-4 text-accent"
                aria-hidden="true"
              >
                ↻
              </span>
              <span>Hands show in your History but don't count on the Leaderboard.</span>
            </li>
            <li className="flex gap-2">
              <LockIcon className="mt-0.5 size-4 shrink-0 text-accent" />
              <span>
                Closes by itself once nobody has sat there for a while, or when you close it.
              </span>
            </li>
          </ul>
        </section>
      </div>

      {create.isError && !serverNameError && <Alert tone="error">{create.error.message}</Alert>}
      <div className="flex flex-col items-center gap-2 md:items-end">
        <Button
          type="submit"
          className="w-full px-8 text-base md:w-auto"
          loading={create.isPending}
          disabled={!blinds || !clock}
        >
          {create.isPending ? 'Opening…' : 'Create table'}
        </Button>
      </div>
    </form>
  );
}
