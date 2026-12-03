import { NavLink } from 'react-router';
import { ChipIcon } from '../ui/ChipIcon';
import { formatChips } from '../ui/format';
import { Logo } from '../ui/Logo';

const TABS = [
  { to: '/lobby', label: 'Lobby' },
  { to: '/rules', label: 'Rules' },
];

function Tabs({ className = '' }: { className?: string }) {
  return (
    <nav aria-label="Main" className={className}>
      <ul className="flex h-full">
        {TABS.map((tab) => (
          <li key={tab.to} className="flex-1 sm:flex-none">
            <NavLink
              to={tab.to}
              className={({ isActive }) =>
                `flex h-full min-h-11 items-center justify-center border-b-2 px-4 text-[15px] font-semibold transition-colors ${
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

/** Header for signed-in pages: logo, tabs, balance, user, log out. Tabs get their own row on phones. */
export function AppHeader({
  username,
  balance,
  onLogout,
}: {
  username?: string;
  balance?: number;
  onLogout: () => void;
}) {
  const initials = username?.slice(0, 2).toUpperCase() ?? '';
  return (
    <header className="border-b border-border">
      <div className="flex h-16 items-center justify-between gap-4 px-4 md:px-7">
        <div className="flex h-full items-center gap-6">
          <Logo className="text-[17px]" />
          <Tabs className="hidden h-full sm:block" />
        </div>
        <div className="flex items-center gap-2 md:gap-3.5">
          {balance !== undefined && (
            <div className="hidden h-9 items-center gap-2 rounded-full border border-border bg-surface px-3 md:flex">
              <ChipIcon className="size-[18px] text-accent" />
              <span className="text-[15px] font-semibold">{formatChips(balance)}</span>
            </div>
          )}
          {username && (
            <div className="flex items-center gap-2">
              <div
                className="grid size-8 place-items-center rounded-full bg-[#2b3a4a] text-[13px] font-bold"
                aria-hidden="true"
              >
                {initials}
              </div>
              <span className="hidden text-[15px] font-medium md:inline">{username}</span>
            </div>
          )}
          <button
            type="button"
            onClick={onLogout}
            className="h-11 rounded-lg border border-border px-3 text-sm text-text-2 hover:bg-surface"
          >
            Log out
          </button>
        </div>
      </div>
      <Tabs className="h-12 border-t border-border sm:hidden" />
    </header>
  );
}
