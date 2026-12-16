import { ProfileLink, ShellHeader, countLabel, type ShellTab } from '@sanath-upadhya/app-shell';
import { ChipIcon } from '@sanath-upadhya/playing-cards';
import { formatChips } from '@sanath-upadhya/ui';
import type { Avatar as AvatarKey } from '../core/api/types';
import { Avatar } from '../ui/Avatar';
import { Logo } from '../ui/Logo';

/**
 * The game's tabs. Rules shows from `sm` up (phones reach it from the footer), Analytics only for
 * staff from `sm` up (phones reach it from the profile's Staff tools), Admin only for admins from
 * `lg` up where seven tabs fit (smaller screens use the profile's Staff tools).
 */
function gameTabs(invites: number, staff: boolean, admin: boolean): ShellTab[] {
  return [
    {
      to: '/lobby',
      label: 'Lobby',
      badge: { count: invites, label: countLabel(invites, 'invite', 'invites') },
    },
    { to: '/practice', label: 'Practice' },
    { to: '/history', label: 'History' },
    { to: '/coach', label: 'Coach' },
    { to: '/leaderboard', label: 'Leaderboard' },
    { to: '/rules', label: 'Rules', showFrom: 'sm' },
    ...(staff ? [{ to: '/analytics', label: 'Analytics', showFrom: 'sm' } as const] : []),
    ...(admin ? [{ to: '/admin', label: 'Admin', showFrom: 'lg' } as const] : []),
  ];
}

/**
 * Header for signed-in pages (the shell's header with the game's tabs): logo, tabs, balance, user
 * (links to their profile), log out. Tabs get their own row on phones.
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
    <ShellHeader
      logo={<Logo className="text-[17px]" />}
      tabs={gameTabs(invites, staff, admin)}
      end={
        <>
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
            <ProfileLink
              to="/profile"
              tour="profile"
              name={username}
              picture={<Avatar avatar={avatar} username={username} />}
              badge={{
                count: friendRequests,
                label: countLabel(friendRequests, 'friend request', 'friend requests'),
              }}
            />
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
        </>
      }
    />
  );
}
