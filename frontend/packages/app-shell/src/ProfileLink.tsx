import type { ReactNode } from 'react';
import { NavLink } from 'react-router';
import type { ShellBadge } from './core/shell.ts';

/**
 * The signed-in user in the header: their picture (and name from `md` up), linking to their
 * profile, with a dot when something waits for them there.
 */
export function ProfileLink({
  to,
  name,
  picture,
  badge,
  tour,
}: {
  to: string;
  name: string;
  /** Their avatar, about 32 px. */
  picture: ReactNode;
  badge?: ShellBadge;
  tour?: string;
}) {
  const waiting = badge !== undefined && badge.count > 0;
  return (
    <NavLink
      to={to}
      data-tour={tour}
      aria-label={waiting ? `Your profile, ${badge.label}` : 'Your profile'}
      className={({ isActive }) =>
        `flex min-h-11 min-w-11 items-center justify-center gap-2 rounded-full p-1.5 transition-colors hover:bg-surface md:pr-3 ${
          isActive ? 'bg-surface' : ''
        }`
      }
    >
      <span className="relative shrink-0">
        {picture}
        {waiting && (
          <span
            aria-hidden="true"
            className="absolute -right-0.5 -top-0.5 size-3 rounded-full bg-accent ring-2 ring-bg"
          />
        )}
      </span>
      <span className="hidden text-[15px] font-medium md:inline">{name}</span>
    </NavLink>
  );
}
