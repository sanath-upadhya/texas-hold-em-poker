import { NavLink } from 'react-router';
import type { Avatar as AvatarKey } from '../core/api/types';
import { Avatar } from '../ui/Avatar';
import { ChipIcon } from '../ui/ChipIcon';
import { formatChips } from '../ui/format';
import { Logo } from '../ui/Logo';

const TABS = [
  { to: '/lobby', label: 'Lobby' },
  { to: '/practice', label: 'Practice' },
  { to: '/history', label: 'History' },
  { to: '/leaderboard', label: 'Leaderboard' },
  { to: '/rules', label: 'Rules' },
];

function Tabs({ className = '' }: { className?: string }) {
  return (
    <nav aria-label="Main" className={className}>
      <ul className="flex h-full">
        {TABS.map((tab) => (
          <li key={tab.to} className="flex-auto sm:flex-none">
            <NavLink
              to={tab.to}
              className={({ isActive }) =>
                `flex h-full min-h-11 items-center justify-center border-b-2 px-2 text-[15px] sm:px-4 font-semibold transition-colors ${
                  isActive
                    ? 'border-accent text-text'
                    : 'border-transparent text-muted hover:text-text'
                }`
              }
            >
              {tab.label}
            </NavLink>
          </li>
        ))}
      </ul>
    </nav>
  );
}

/**
 * Header for signed-in pages: logo, tabs, balance, user (links to their profile), log out. Tabs
 * get their own row on phones.
 */
export function AppHeader({
  username,
  avatar,
  balance,
  onLogout,
}: {
  username?: string;
  avatar?: AvatarKey;
  balance?: number;
  onLogout: () => void;
}) {
  return (
    <header className="border-b border-border">
      <div className="flex h-16 items-center justify-between gap-4 px-4 md:px-7">
        <div className="flex h-full items-center gap-6">
          <Logo className="text-[17px]" />
          <Tabs className="hidden h-full sm:block" />
        </div>
        <div className="flex items-center gap-2 md:gap-3.5">
          {balance !== undefined && (
            <div
              className="flex h-9 items-center gap-1.5 rounded-full border border-border bg-surface px-2.5 md:gap-2 md:px-3"
              title="Chip balance"
            >
              <ChipIcon className="size-4 text-accent md:size-[18px]" />
              <span className="text-[14px] font-semibold md:text-[15px]">
                <span className="sr-only">Chip balance </span>
                {formatChips(balance)}
              </span>
            </div>
          )}
          {username && (
            <NavLink
              to="/profile"
              aria-label="Your profile"
              className={({ isActive }) =>
                `flex min-h-11 min-w-11 items-center justify-center gap-2 rounded-full p-1.5 transition-colors hover:bg-surface md:pr-3 ${
                  isActive ? 'bg-surface' : ''
                }`
              }
            >
              <Avatar avatar={avatar} username={username} />
              <span className="hidden text-[15px] font-medium md:inline">{username}</span>
            </NavLink>
          )}
          <button
            type="button"
            onClick={onLogout}
            className="h-11 whitespace-nowrap rounded-lg border border-border px-3 text-sm text-text-2 hover:bg-surface"
          >
            Log out
          </button>
        </div>
      </div>
      <Tabs className="h-12 border-t border-border sm:hidden" />
    </header>
  );
}
