import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useServices } from '../../app/services';
import { formatWhen } from '../../core/admin/admin';
import {
  changesDatabase,
  changesLine,
  deployBy,
  duration,
  stepName,
} from '../../core/admin/deploy';
import type { DeployOverviewResponse, DeployResponse } from '../../core/api/types';
import { Alert } from '../../ui/Alert';
import { Button } from '../../ui/Button';
import { TextField } from '../../ui/TextField';
import { sentAgo } from '../private/format';

const card = 'rounded-2xl border border-border bg-surface';
const heading = 'text-[13px] font-semibold uppercase tracking-[.08em] text-muted';
/** While a deploy waits or runs, check often so each step shows; otherwise now and then. */
const ACTIVE_POLL_MS = 3000;
const IDLE_POLL_MS = 30_000;

/** The admin console's Deploy tab: what's live, the newest release, and Deploy latest. */
export function DeployTab() {
  const { api } = useServices();
  const deploy = useQuery({
    queryKey: ['admin', 'deploy'],
    queryFn: () => api.adminDeploy(),
    refetchInterval: (q) => (q.state.data?.current ? ACTIVE_POLL_MS : IDLE_POLL_MS),
  });
  const data = deploy.data;

  return (
    <section className="flex flex-col gap-5" aria-label="Deploy">
      <p className="text-[13px] text-muted">
        Put the newest release on the live site. A release is a version tag (like v1.4.0) on a
        master commit that passed CI; merges alone aren't released. The server backs up the database
        first and replaces one backend at a time, so players stay connected and hands keep going.
        Every deploy is logged.
      </p>
      {deploy.isError && !data && <Alert tone="error">{deploy.error.message}</Alert>}
      {deploy.isPending && <p className="text-muted">Loading…</p>}
      {data && (
        <>
          <HelperWarning data={data} />
          <div className="grid gap-5 md:grid-cols-2">
            <LiveCard data={data} />
            <NewestCard data={data} />
          </div>
          {data.current ? (
            <CurrentCard current={data.current} steps={data.steps} />
          ) : (
            !data.upToDate && data.newest && <DeployCard data={data} />
          )}
          <History data={data} />
        </>
      )}
    </section>
  );
}

/** The helper on the server hasn't checked in lately: a deploy wouldn't start. */
function HelperWarning({ data }: { data: DeployOverviewResponse }) {
  if (data.helper.online) return null;
  const seen = data.helper.lastSeenAt;
  return (
    <div
      role="status"
      className="rounded-xl border border-[#7a5a1e] bg-[#3a2f17] px-4 py-3 text-[14px] text-[#ffe2a8]"
    >
      <strong className="font-semibold">
        {seen
          ? `The server’s deploy helper hasn’t checked in since ${formatWhen(seen)} (${sentAgo(seen)}).`
          : 'The server’s deploy helper hasn’t checked in yet.'}
      </strong>{' '}
      Deploys can’t start until it does. On the server, run{' '}
      <code className="rounded bg-black/30 px-1">systemctl status holdem-deploy.timer</code>
      {seen ? '.' : ', or set it up as the Operations guide describes (Deploy from Admin).'}
    </div>
  );
}

function LiveCard({ data }: { data: DeployOverviewResponse }) {
  const live = data.live;
  return (
    <div className={`${card} flex flex-col gap-2 p-5`}>
      <h2 className={heading}>Live now</h2>
      {live ? (
        <>
          <p className="font-mono text-[15px] font-semibold">{live.version}</p>
          {live.title && (
            <p className="text-[14px] text-text-2">
              {live.title} {live.pr !== null && <span className="text-muted">(#{live.pr})</span>}
            </p>
          )}
          {live.deployedAt && (
            <p className="text-[13px] text-muted">
              Deployed {formatWhen(live.deployedAt)} · {sentAgo(live.deployedAt)}
            </p>
          )}
          {data.upToDate && <p className="text-[14px] font-semibold text-success">Up to date</p>}
        </>
      ) : (
        <p className="text-[14px] text-text-2">
          Not known yet. The deploy helper reports it when it checks in.
        </p>
      )}
    </div>
  );
}

function NewestCard({ data }: { data: DeployOverviewResponse }) {
  const newest = data.newest;
  return (
    <div className={`${card} flex flex-col gap-2 p-5`}>
      <h2 className={heading}>Newest release</h2>
      {!newest ? (
        <p className="text-[14px] text-text-2">
          No release yet. Releases come from version tags (like v1.0.0) on master.
        </p>
      ) : data.upToDate ? (
        <p className="text-[14px] text-text-2">
          The live site runs the newest release. A new one shows here a few minutes after its
          version tag is pushed and its images are built.
        </p>
      ) : (
        <>
          <p className="font-mono text-[15px] font-semibold">{newest.version}</p>
          <p className="text-[13px] text-muted">
            Released {formatWhen(newest.mergedAt)} · {sentAgo(newest.mergedAt)}
          </p>
          {newest.changes.length > 0 ? (
            <>
              <h3 className="mt-1 text-[14px] font-semibold">
                {changesLine(newest.changes.length)}
              </h3>
              <ul className="flex flex-col gap-1.5 text-[14px] text-text-2">
                {newest.changes.map((c, i) => (
                  <li key={i} className="grid grid-cols-[auto_1fr] items-baseline gap-x-2">
                    <span className="text-muted">{c.pr === null ? '·' : `#${c.pr}`}</span>
                    <span>
                      {c.title}{' '}
                      {c.migration && (
                        <span className="whitespace-nowrap rounded-full border border-accent/40 bg-accent/10 px-2 py-0.5 text-[12px] font-semibold text-accent">
                          Database change
                        </span>
                      )}
                    </span>
                  </li>
                ))}
              </ul>
            </>
          ) : (
            <p className="text-[14px] text-text-2">
              {newest.title}{' '}
              {newest.pr !== null && <span className="text-muted">(#{newest.pr})</span>}
            </p>
          )}
        </>
      )}
    </div>
  );
}

function DeployCard({ data }: { data: DeployOverviewResponse }) {
  const { api } = useServices();
  const queryClient = useQueryClient();
  const [confirming, setConfirming] = useState(false);
  const [note, setNote] = useState('');
  const request = useMutation({
    mutationFn: () => api.adminRequestDeploy(note),
    onSuccess: (overview) => {
      queryClient.setQueryData(['admin', 'deploy'], overview);
      void queryClient.invalidateQueries({ queryKey: ['admin', 'actions'] });
      setConfirming(false);
      setNote('');
    },
  });
  const newest = data.newest!;
  const last = data.recent[0];
  const failed = last?.status === 'FAILED' ? last : null;

  return (
    <div className={`${card} flex flex-col gap-4 p-5`}>
      {failed && (
        <Alert tone="error">
          The last deploy, of {failed.version}, failed. {failed.error ?? ''}
          {data.live && ` The live site runs ${data.live.version}.`}
        </Alert>
      )}
      {confirming ? (
        <form
          aria-label="Deploy the newest release"
          className="flex flex-col gap-3"
          onSubmit={(e) => {
            e.preventDefault();
            request.mutate();
          }}
        >
          <h2 className="text-[17px] font-bold">Deploy {newest.version} to the live site?</h2>
          <ul className="list-disc pl-5 text-[14px] text-text-2">
            <li>The database is backed up first.</li>
            {changesDatabase(newest) && (
              <li>It includes a database change, which deploying an older version can’t undo.</li>
            )}
            <li>It takes about 5 minutes. Players stay connected.</li>
          </ul>
          <div className="md:w-[420px]">
            <TextField
              label="Note (optional)"
              placeholder="Shown in the Activity log"
              maxLength={200}
              value={note}
              onChange={(e) => setNote(e.target.value)}
            />
          </div>
          {request.isError && <Alert tone="error">{request.error.message}</Alert>}
          <div className="flex flex-wrap gap-2">
            <Button type="submit" disabled={request.isPending}>
              {request.isPending ? 'Asking the server…' : 'Deploy now'}
            </Button>
            <Button
              type="button"
              variant="ghost"
              onClick={() => {
                setConfirming(false);
                request.reset();
              }}
            >
              Cancel
            </Button>
          </div>
        </form>
      ) : (
        <div className="flex flex-col gap-3 md:flex-row md:items-center md:justify-between">
          <div className="flex flex-col gap-0.5">
            <h2 className="text-[17px] font-bold">
              {failed ? 'Try the deploy again' : 'A newer release is ready'}
            </h2>
            <p className="text-[14px] text-text-2">
              {data.helper.online
                ? 'The server starts within a minute of your click.'
                : 'Waiting for the server’s deploy helper to check in.'}
            </p>
          </div>
          <Button
            disabled={!data.helper.online}
            className="md:min-w-[180px]"
            onClick={() => setConfirming(true)}
          >
            Deploy latest
          </Button>
        </div>
      )}
    </div>
  );
}

/** A deploy waiting for the helper, or running with its steps. */
function CurrentCard({ current, steps }: { current: DeployResponse; steps: string[] }) {
  const { api } = useServices();
  const queryClient = useQueryClient();
  const cancel = useMutation({
    mutationFn: () => api.adminCancelDeploy(),
    onSuccess: (overview) => {
      queryClient.setQueryData(['admin', 'deploy'], overview);
      void queryClient.invalidateQueries({ queryKey: ['admin', 'actions'] });
    },
  });

  if (current.status === 'REQUESTED') {
    return (
      <div
        className={`${card} flex flex-col gap-3 p-5 md:flex-row md:items-center md:justify-between`}
      >
        <div className="flex flex-col gap-0.5">
          <h2 className="text-[17px] font-bold">Waiting for the server</h2>
          <p className="text-[14px] text-text-2">
            {deployBy(current)} asked for {current.version} {sentAgo(current.requestedAt)}. The
            server starts it within a minute.
          </p>
          {cancel.isError && <Alert tone="error">{cancel.error.message}</Alert>}
        </div>
        <Button variant="ghost" disabled={cancel.isPending} onClick={() => cancel.mutate()}>
          Cancel deploy
        </Button>
      </div>
    );
  }

  const at = current.step ?? 0;
  return (
    <div className={`${card} flex flex-col gap-3 p-5`} aria-live="polite">
      <h2 className={heading}>Deploying {current.version}</h2>
      <p className="text-[14px] text-text-2">
        Started by {deployBy(current)} {sentAgo(current.startedAt ?? current.requestedAt)}. You can
        leave this page; it keeps going.
      </p>
      <ol className="flex flex-col gap-1.5 text-[14px]">
        {steps.map((s, i) => {
          const n = i + 1;
          const done = n < at;
          const now = n === at;
          return (
            <li key={s} className="flex items-center gap-2.5">
              <span
                aria-hidden
                className={`grid size-5 shrink-0 place-items-center rounded-full text-[12px] font-bold ${
                  done
                    ? 'bg-success text-on-accent'
                    : now
                      ? 'border-2 border-accent text-accent'
                      : 'border border-border text-muted'
                }`}
              >
                {done ? '✓' : n}
              </span>
              <span className={done ? 'text-text-2' : now ? 'font-semibold' : 'text-muted'}>
                {s}
                {now && ' …'}
                <span className="sr-only">{done ? ' (done)' : now ? ' (now)' : ''}</span>
              </span>
            </li>
          );
        })}
      </ol>
    </div>
  );
}

function History({ data }: { data: DeployOverviewResponse }) {
  if (data.recent.length === 0) return null;
  return (
    <div className={`${card} flex flex-col`}>
      <h2 className={`${heading} border-b border-border px-5 py-4`}>Recent deploys</h2>
      <ul>
        {data.recent.map((d) => (
          <li
            key={d.id}
            className="flex flex-col gap-0.5 border-b border-border px-5 py-3 last:border-0"
          >
            <div className="flex flex-col gap-0.5 md:flex-row md:items-center md:justify-between">
              <span className="flex items-center gap-2">
                <span className="font-mono text-[14px] font-semibold">{d.version}</span>
                <Status d={d} />
              </span>
              <span className="text-[13px] text-muted">
                {deployBy(d)} · {formatWhen(d.finishedAt ?? d.requestedAt)}
                {d.status !== 'CANCELLED' &&
                  d.startedAt &&
                  d.finishedAt &&
                  ` · took ${duration(d.startedAt, d.finishedAt)}`}
              </span>
            </div>
            {d.note && <p className="text-[13px] text-text-2">“{d.note}”</p>}
            {d.status === 'FAILED' && (
              <p className="text-[13px] text-danger-text">
                {d.error ?? `Stopped at “${stepName(data.steps, d.step) ?? 'the start'}”.`}
              </p>
            )}
          </li>
        ))}
      </ul>
    </div>
  );
}

function Status({ d }: { d: DeployResponse }) {
  if (d.status === 'SUCCEEDED') return <span className="text-[13px] text-success">Done</span>;
  if (d.status === 'CANCELLED') return <span className="text-[13px] text-muted">Cancelled</span>;
  return (
    <span className="whitespace-nowrap rounded-full border border-danger/50 bg-danger/10 px-2 py-0.5 text-[12px] font-semibold text-danger-text">
      Failed
    </span>
  );
}
