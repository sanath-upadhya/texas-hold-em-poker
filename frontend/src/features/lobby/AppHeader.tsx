import { ChipIcon } from '../../ui/ChipIcon';
import { Logo } from '../../ui/Logo';
import { formatChips } from './format';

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
    <header className="flex h-16 items-center justify-between border-b border-border px-4 md:px-7">
      <Logo className="text-[17px]" />
      <div className="flex items-center gap-2 md:gap-3.5">
        {balance !== undefined && (
          <div className="hidden h-9 items-center gap-2 rounded-full border border-border bg-surface px-3 sm:flex">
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
            <span className="hidden text-[15px] font-medium sm:inline">{username}</span>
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
    </header>
  );
}
