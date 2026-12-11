import { keepPreviousData, useInfiniteQuery, useQuery } from '@tanstack/react-query';
import { useDeferredValue, useState } from 'react';
import { Link, useLocation, useSearchParams } from 'react-router';
import { useServices } from '../../app/services';
import {
  actionBy,
  actionDetail,
  actionText,
  FILTERS,
  filterFromParam,
  formatWhen,
} from '../../core/admin/admin';
import type { AdminActionResponse, AdminUserSummaryResponse } from '../../core/api/types';
import { Alert } from '../../ui/Alert';
import { Avatar } from '../../ui/Avatar';
import { Button } from '../../ui/Button';
import { ChipIcon } from '../../ui/ChipIcon';
import { Segmented } from '../../ui/FormControls';
import { formatChips } from '../../ui/format';
import { TextField } from '../../ui/TextField';
import { sentAgo } from '../private/format';
import { RoleBadge, StatusBadge } from './badges';
import { BotsTab } from './BotsTab';
import { DeployTab } from './DeployTab';
import { InvitesTab } from './InvitesTab';

const card = 'rounded-2xl border border-border bg-surface';

type Tab = 'players' | 'invites' | 'activity' | 'bots' | 'deploy';

/** The Admin tab (admins only): find players, the practice bots' brains, deploys, and the log of what admins changed. */
export function AdminPage() {
  const [params, setParams] = useSearchParams();
  const asked = params.get('tab');
  const tab: Tab =
    asked === 'invites' || asked === 'activity' || asked === 'bots' || asked === 'deploy'
      ? asked
      : 'players';
  const deleted = (useLocation().state as { deleted?: string } | null)?.deleted;

  return (
    <main className="mx-auto flex w-full max-w-[1040px] flex-1 flex-col gap-5 px-4 py-6 md:py-8">
      <div className="flex flex-col gap-1">
        <h1 className="text-2xl font-bold">Admin</h1>
        <p className="text-[14px] text-muted">
          Find players, change roles, adjust chips, lock or delete accounts, check invite bonuses,
          choose how the practice bots play, and deploy new releases. Only admins see this tab, and
          every change is logged.
        </p>
      </div>
      {deleted && <Alert tone="success">Deleted {deleted}'s account.</Alert>}
      <div
        role="tablist"
        aria-label="Admin"
        className="flex gap-1 overflow-x-auto border-b border-border"
      >
        {(
          [
            ['players', 'Players'],
            ['invites', 'Invites'],
            ['bots', 'Bots'],
            ['deploy', 'Deploy'],
            ['activity', 'Activity log'],
          ] as const
        ).map(([id, name]) => (
          <button
            key={id}
            type="button"
            role="tab"
            aria-selected={tab === id}
            onClick={() => setParams(id === 'players' ? {} : { tab: id }, { replace: true })}
            className={`min-h-11 whitespace-nowrap border-b-2 px-4 text-[15px] font-semibold ${
              tab === id
                ? 'border-accent text-text'
                : 'border-transparent text-muted hover:text-text'
            }`}
          >
            {name}
          </button>
        ))}
      </div>
      {tab === 'players' ? (
        <Players />
      ) : tab === 'invites' ? (
        <InvitesTab />
      ) : tab === 'bots' ? (
        <BotsTab />
      ) : tab === 'deploy' ? (
        <DeployTab />
      ) : (
        <ActivityLog />
      )}
    </main>
  );
}

function lastSeen(u: AdminUserSummaryResponse): string {
  if (u.playing) return 'Playing now';
  return u.lastSeenAt ? sentAgo(u.lastSeenAt) : 'Never';
}

function Players() {
  const { api } = useServices();
  const [params, setParams] = useSearchParams();
  const filter = filterFromParam(params.get('filter'));
  const [q, setQ] = useState(params.get('q') ?? '');
  const query = useDeferredValue(q.trim());
  // A new search or filter starts again from page 1.
  const listKey = `${filter}:${query}`;
  const [paging, setPaging] = useState({ listKey, page: 0 });
  const page = paging.listKey === listKey ? paging.page : 0;
  const setPage = (p: number) => setPaging({ listKey, page: p });

  const users = useQuery({
    queryKey: ['admin', 'users', query, filter, page],
    queryFn: () => api.adminUsers(query, filter, page),
    placeholderData: keepPreviousData,
  });
  const data = users.data;
  const pages = data ? Math.max(1, Math.ceil(data.total / data.pageSize)) : 1;

  const setFilter = (f: string) => {
    const next = new URLSearchParams(params);
    if (f === 'all') next.delete('filter');
    else next.set('filter', f);
    setParams(next, { replace: true });
  };

  return (
    <section className="flex flex-col gap-4" aria-label="Players">
      <div className="flex flex-col gap-3 md:flex-row md:items-end">
        <div className="md:w-[420px]">
          <TextField
            label="Search players"
            type="search"
            placeholder="Username or email"
            maxLength={100}
            value={q}
            onChange={(e) => setQ(e.target.value)}
          />
        </div>
        <Segmented label="Show" value={filter} onChange={setFilter} options={FILTERS} />
      </div>

      {users.isError && <Alert tone="error">{users.error.message}</Alert>}
      {users.isPending && <p className="text-muted">Loading players…</p>}

      {data && (
        <>
          <p className="text-[13px] text-muted" aria-live="polite">
            {data.total === 1 ? '1 player' : `${formatChips(data.total)} players`}
            {query && ` match “${query}”`} · most recently seen first
          </p>

          {data.users.length > 0 && (
            <>
              {/* Wider screens: a table. */}
              <div className={`${card} hidden md:block`}>
                <table className="w-full text-left text-[14px]">
                  <thead>
                    <tr className="border-b border-border text-[12px] uppercase tracking-[.06em] text-muted">
                      <th className="px-5 py-3 font-semibold">Player</th>
                      <th className="px-3 py-3 font-semibold">Role</th>
                      <th className="px-3 py-3 font-semibold">Status</th>
                      <th className="px-3 py-3 text-right font-semibold">Chips</th>
                      <th className="px-3 py-3 text-right font-semibold">Hands</th>
                      <th className="px-5 py-3 font-semibold">Last seen</th>
                    </tr>
                  </thead>
                  <tbody>
                    {data.users.map((u) => (
                      <tr
                        key={u.username}
                        className="border-b border-border last:border-0 hover:bg-surface-2/50"
                      >
                        <td className="px-5 py-2.5">
                          <Link
                            to={`/admin/users/${encodeURIComponent(u.username)}`}
                            className="flex min-h-11 items-center gap-3"
                          >
                            <Avatar avatar={u.avatar} username={u.username} className="size-9" />
                            <span className="flex min-w-0 flex-col">
                              <span className="truncate font-semibold text-text">{u.username}</span>
                              <span className="truncate text-[12px] text-muted">{u.email}</span>
                            </span>
                          </Link>
                        </td>
                        <td className="px-3">
                          <RoleBadge role={u.role} />
                        </td>
                        <td className="px-3">
                          <StatusBadge status={u.status} />
                        </td>
                        <td className="px-3 text-right tabular-nums">{formatChips(u.chips)}</td>
                        <td className="px-3 text-right tabular-nums">
                          {formatChips(u.handsPlayed)}
                        </td>
                        <td className="px-5 text-text-2">{lastSeen(u)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>

              {/* Phones: cards. */}
              <ul className="flex flex-col gap-2 md:hidden">
                {data.users.map((u) => (
                  <li key={u.username}>
                    <Link
                      to={`/admin/users/${encodeURIComponent(u.username)}`}
                      className="flex items-center gap-3 rounded-2xl border border-border bg-surface p-3.5"
                    >
                      <Avatar avatar={u.avatar} username={u.username} className="size-10" />
                      <span className="flex min-w-0 flex-1 flex-col gap-0.5">
                        <span className="flex min-w-0 items-center gap-2">
                          <span className="truncate font-semibold">{u.username}</span>
                          {u.role !== 'PLAYER' && <RoleBadge role={u.role} />}
                          {u.status === 'LOCKED' && <StatusBadge status={u.status} />}
                        </span>
                        <span className="flex items-center gap-1 text-[13px] text-muted">
                          <ChipIcon className="size-3.5 text-accent" />
                          {formatChips(u.chips)} · {lastSeen(u)}
                        </span>
                      </span>
                      <span aria-hidden="true" className="text-muted">
                        ›
                      </span>
                    </Link>
                  </li>
                ))}
              </ul>
            </>
          )}

          {pages > 1 && (
            <nav aria-label="Pages" className="flex items-center justify-between gap-3">
              <Button variant="ghost" disabled={page === 0} onClick={() => setPage(page - 1)}>
                Previous
              </Button>
              <span className="text-[14px] text-muted">
                Page {page + 1} of {pages}
              </span>
              <Button
                variant="ghost"
                disabled={page + 1 >= pages}
                onClick={() => setPage(page + 1)}
              >
                Next
              </Button>
            </nav>
          )}
        </>
      )}
    </section>
  );
}

function ActivityLog() {
  const { api } = useServices();
  const log = useInfiniteQuery({
    queryKey: ['admin', 'actions'],
    queryFn: ({ pageParam }) => api.adminActions(pageParam),
    initialPageParam: undefined as number | undefined,
    getNextPageParam: (last) => last.nextBefore ?? undefined,
  });
  const actions = log.data?.pages.flatMap((p) => p.actions) ?? [];

  return (
    <section className="flex flex-col gap-3" aria-label="Activity log">
      <p className="text-[13px] text-muted">
        Everything admins changed, newest first. Entries are kept for good and can't be edited.
      </p>
      {log.isError && <Alert tone="error">{log.error.message}</Alert>}
      {log.isPending && <p className="text-muted">Loading the log…</p>}
      {log.isSuccess && actions.length === 0 && (
        <p className={`${card} p-5 text-muted`}>No admin changes yet.</p>
      )}
      {actions.length > 0 && (
        <ul className={`${card} flex flex-col`}>
          {actions.map((a) => (
            <li
              key={a.id}
              className="flex flex-col gap-1 border-b border-border px-5 py-3.5 last:border-0 md:flex-row md:items-start md:gap-4"
            >
              <span className="shrink-0 text-[13px] text-muted md:w-36">
                {formatWhen(a.createdAt)}
              </span>
              <ActionLine action={a} />
            </li>
          ))}
        </ul>
      )}
      {log.hasNextPage && (
        <Button
          variant="ghost"
          className="self-center"
          loading={log.isFetchingNextPage}
          onClick={() => log.fetchNextPage()}
        >
          Show older
        </Button>
      )}
    </section>
  );
}

/** "sanath adjusted the chips of jamie_r +5,000" and the reason under it. */
export function ActionLine({
  action: a,
  linkTarget = true,
}: {
  action: AdminActionResponse;
  linkTarget?: boolean;
}) {
  const detail = actionDetail(a);
  const deleted = a.target === 'Deleted player';
  return (
    <span className="flex min-w-0 flex-1 flex-col gap-0.5">
      <span className="text-[15px]">
        <span className="font-semibold">{actionBy(a)}</span>{' '}
        <span className="text-text-2">{actionText(a)}</span>{' '}
        {a.target === null ? null : linkTarget && !deleted ? (
          <Link
            to={`/admin/users/${encodeURIComponent(a.target)}`}
            className="font-semibold text-accent hover:underline"
          >
            {a.target}
          </Link>
        ) : (
          <span className="font-semibold">{a.target}</span>
        )}
        {detail && <span className="ml-1.5 font-semibold tabular-nums">{detail}</span>}
      </span>
      {a.reason && <span className="break-words text-[13px] text-text-2">“{a.reason}”</span>}
    </span>
  );
}
