import { useQuery } from '@tanstack/react-query';
import { useState, type FormEvent } from 'react';
import { Link, useNavigate } from 'react-router';
import { useServices } from '../../app/services';
import type { PrivateTableResponse } from '../../core/api/types';
import {
  INVITE_CODE_LENGTH,
  isInviteCode,
  normalizeInviteCode,
} from '../../core/privateTables/invite';
import { Alert } from '../../ui/Alert';
import { Button } from '../../ui/Button';
import { blindsAndClock } from './format';
import { FeltIcon } from './parts';

/** The lobby's private tables: yours (hosted or joined), Create a table, and Join with a code. */
export function PrivateTablesSection() {
  const { api } = useServices();
  const mine = useQuery({
    queryKey: ['private-tables'],
    queryFn: api.privateTables,
    refetchInterval: 5000,
  });
  const hosting = mine.data?.some((t) => t.host) ?? false;

  return (
    <section
      aria-labelledby="private-heading"
      data-tour="private-tables"
      className="flex flex-col gap-3"
    >
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2
          id="private-heading"
          className="text-[13px] font-semibold uppercase tracking-[.08em] text-muted"
        >
          Private tables
        </h2>
        {mine.data && !hosting && (
          <Link
            to="/private/new"
            className="inline-flex min-h-11 items-center gap-2 rounded-[10px] bg-accent px-4 text-[15px] font-bold text-on-accent hover:bg-accent-hover"
          >
            <span aria-hidden="true" className="text-lg leading-none">
              +
            </span>
            Create a table
          </Link>
        )}
      </div>
      <p className="-mt-1 text-[13px] text-muted">
        Play with friends at a table only people with your invite link can join.
      </p>
      {mine.isError && (
        <Alert tone="error">Couldn't load your private tables. {mine.error.message}</Alert>
      )}
      {mine.data && mine.data.length > 0 && (
        <ul className="grid gap-3 md:grid-cols-2" aria-label="Your private tables">
          {mine.data.map((table) => (
            <li key={table.id}>
              <PrivateTableCard table={table} />
            </li>
          ))}
        </ul>
      )}
      <JoinWithCode />
    </section>
  );
}

function PrivateTableCard({ table }: { table: PrivateTableResponse }) {
  return (
    <div className="flex items-center gap-3.5 rounded-2xl border border-border bg-surface p-4">
      <FeltIcon />
      <div className="flex min-w-0 flex-1 flex-col gap-0.5">
        <h3 className="truncate text-base font-semibold">{table.name}</h3>
        <p className="text-[13px] text-muted">
          {table.host ? "You're the host" : `Host ${table.hostName}`} · {blindsAndClock(table)}
        </p>
        <p className={`text-[13px] ${table.closing ? 'text-muted' : 'text-success'}`}>
          {table.closing ? 'Closing after this hand' : `${table.players}/${table.maxSeats} seated`}
        </p>
      </div>
      <Link
        to={`/tables/${table.id}`}
        aria-label={`Open ${table.name}`}
        className="inline-flex min-h-11 items-center rounded-[10px] bg-accent px-4 text-[15px] font-bold text-on-accent hover:bg-accent-hover"
      >
        Open
      </Link>
    </div>
  );
}

/** Typed (or pasted) an invite code or link: on to the invite page. */
function JoinWithCode() {
  const navigate = useNavigate();
  const [value, setValue] = useState('');
  const [error, setError] = useState<string | null>(null);

  function onSubmit(event: FormEvent) {
    event.preventDefault();
    const code = normalizeInviteCode(value);
    if (!isInviteCode(code)) {
      setError(`An invite code has ${INVITE_CODE_LENGTH} letters and numbers.`);
      return;
    }
    navigate(`/join/${code}`);
  }

  return (
    <form
      onSubmit={onSubmit}
      noValidate
      className="flex flex-col gap-1.5 rounded-2xl border border-dashed border-border px-4 py-3"
    >
      <div className="flex flex-wrap items-center gap-2">
        <label htmlFor="invite-code" className="text-[15px] text-text-2">
          Got an invite code?
        </label>
        <div className="flex flex-1 gap-2 sm:flex-none">
          <input
            id="invite-code"
            value={value}
            autoComplete="off"
            autoCapitalize="characters"
            spellCheck={false}
            aria-invalid={error ? true : undefined}
            aria-describedby={error ? 'invite-code-error' : undefined}
            onChange={(e) => {
              setValue(e.target.value);
              setError(null);
            }}
            placeholder="e.g. K7QM42"
            className="h-11 min-w-0 flex-1 rounded-[10px] border border-border bg-surface px-3 font-mono text-base uppercase tracking-[.2em] placeholder:font-sans placeholder:normal-case placeholder:tracking-normal placeholder:text-[#6b7785] focus:outline-2 focus:outline-offset-1 focus:outline-accent sm:w-44"
          />
          <Button type="submit" variant="secondary">
            Join
          </Button>
        </div>
      </div>
      {error && (
        <span id="invite-code-error" className="text-[13px] text-danger-text">
          {error}
        </span>
      )}
    </form>
  );
}
