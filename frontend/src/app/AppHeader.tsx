import { NavLink } from 'react-router';
import type { Avatar as AvatarKey } from '../core/api/types';
import { Avatar } from '../ui/Avatar';
import { ChipIcon } from '@sanath-upadhya/playing-cards';
import { formatChips } from '@sanath-upadhya/ui';
import { Logo } from '../ui/Logo';

const TABS = [
  { to: '/lobby', label: 'Lobby' },
  { to: '/practice', label: 'Practice' },
  { to: '/history', label: 'History' },
  { to: '/coach', label: 'Coach' },
  { to: '/leaderboard', label: 'Leaderboard' },
  { to: '/rules', label: 'Rules' },
];

/** Staff only, and on wider screens only: phones reach it from the profile's Staff tools. */
const ANALYTICS_TAB = { to: '/analytics', label: 'Analytics' };
/** Admins only, from `lg` up where seven tabs fit; smaller screens use the profile's Staff tools. */
const ADMIN_TAB = { to: '/admin', label: 'Admin' };

function Tabs({
  className = '',
  invites = 0,
  staff = false,
  admin = false,
}: {
  className?: string;
  invites?: number;
  staff?: boolean;
  admin?: boolean;
}) {
  const tabs = [...TABS, ...(staff ? [ANALYTICS_TAB] : []), ...(admin ? [ADMIN_TAB] : [])];
  return (
    <nav aria-label="Main" className={className}>
      <ul className="flex h-full">
        {tabs.map((tab) => (
          <li
            key={tab.to}
            className={`flex-auto sm:flex-none ${
              tab === ADMIN_TAB ? 'hidden lg:block' : tab.to === '/rules' ? 'hidden sm:block' : ''
            }`}
          >
            <NavLink
              to={tab.to}
              data-tour={`tab-${tab.to.slice(1)}`}
              className={({ isActive }) =>
                `flex h-full min-h-11 items-center justify-center border-b-2 px-2 text-[15px] sm:px-4 font-semibold transition-colors ${
                  isActive
                    ? 'border-accent text-text'
                    : 'border-transparent text-muted hover:text-text'
                }`
              }
            >
              {tab.label}
              {tab.to === '/lobby' && <InviteBadge count={invites} />}
            </NavLink>
          </li>
        ))}
      </ul>
    </nav>
  );
}

/**
 * How many private-table invites are waiting: a count from `sm` up, a dot on phones (where the
 * five tabs leave no room for more). The count is in the tab's name for screen readers.
 */
function InviteBadge({ count }: { count: number }) {
  if (count <= 0) return null;
  const label = count === 1 ? '1 invite' : `${count} invites`;
  return (
    <>
      <span className="sr-only">, {label}</span>
      <span
        aria-hidden="true"
        className="ml-1 inline-block size-2 shrink-0 rounded-full bg-accent sm:ml-1.5 sm:inline-grid sm:size-auto sm:min-w-5 sm:place-items-center sm:px-1.5 sm:text-[12px] sm:font-bold sm:leading-5 sm:text-on-accent"
      >
        <span className="hidden sm:inline">{count}</span>
      </span>
    </>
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
  invites = 0,
  friendRequests = 0,
  staff = false,
  admin = false,
  onTour,
  onLogout,
}: {
  username?: string;
  avatar?: AvatarKey;
  balance?: number;
  /** Private-table invites waiting for an answer (a badge on the Lobby tab). */
  invites?: number;
  /** Friend requests waiting for an answer (a dot on your avatar). */
  friendRequests?: number;
  /** Analytics staff or admin: adds the Analytics tab (not on phones, where five tabs fill the row). */
  staff?: boolean;
  /** Admin: adds the Admin tab from `lg` up. */
  admin?: boolean;
  /** Starts this page's guided tour: a ? button from `sm` up, on pages that have a tour. */
  onTour?: () => void;
  onLogout: () => void;
}) {
  return (
    <header className="border-b border-border">
      <div className="flex h-16 items-center justify-between gap-4 px-4 md:px-7">
        <div className="flex h-full items-center gap-6">
          <Logo className="text-[17px]" />
          <Tabs className="hidden h-full sm:block" invites={invites} staff={staff} admin={admin} />
        </div>
        <div className="flex items-center gap-2 md:gap-3.5">
          {balance !== undefined && (
            <div
              data-tour="balance"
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
              data-tour="profile"
              aria-label={
                friendRequests > 0
                  ? `Your profile, ${friendRequests === 1 ? '1 friend request' : `${friendRequests} friend requests`}`
                  : 'Your profile'
              }
              className={({ isActive }) =>
                `flex min-h-11 min-w-11 items-center justify-center gap-2 rounded-full p-1.5 transition-colors hover:bg-surface md:pr-3 ${
                  isActive ? 'bg-surface' : ''
                }`
              }
            >
              <span className="relative shrink-0">
                <Avatar avatar={avatar} username={username} />
                {friendRequests > 0 && (
                  <span
                    aria-hidden="true"
                    className="absolute -right-0.5 -top-0.5 size-3 rounded-full bg-accent ring-2 ring-bg"
                  />
                )}
              </span>
              <span className="hidden text-[15px] font-medium md:inline">{username}</span>
            </NavLink>
          )}
          {onTour && (
            <button
              type="button"
              onClick={onTour}
              data-tour="tour-button"
              aria-label="Tour this page"
              title="Tour this page"
              className="hidden size-11 shrink-0 place-items-center rounded-full border border-border text-[17px] font-bold text-text-2 hover:bg-surface hover:text-text sm:grid"
            >
              ?
            </button>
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
      <Tabs className="h-12 border-t border-border sm:hidden" invites={invites} />
    </header>
  );
}
