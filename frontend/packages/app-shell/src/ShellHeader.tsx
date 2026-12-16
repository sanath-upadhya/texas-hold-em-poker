import type { ReactNode } from 'react';
import { NavLink } from 'react-router';
import { CountBadge } from './CountBadge.tsx';
import { tabTourName, type ShellTab } from './core/shell.ts';

const SHOW_FROM = { always: '', sm: 'hidden sm:block', lg: 'hidden lg:block' } as const;

function Tabs({ tabs, className }: { tabs: ShellTab[]; className: string }) {
  return (
    <nav aria-label="Main" className={className}>
      <ul className="flex h-full">
        {tabs.map((tab) => (
          <li
            key={tab.to}
            className={`flex-auto sm:flex-none ${SHOW_FROM[tab.showFrom ?? 'always']}`}
          >
            <NavLink
              to={tab.to}
              data-tour={tabTourName(tab.to)}
              className={({ isActive }) =>
                `flex h-full min-h-11 items-center justify-center border-b-2 px-2 text-[15px] sm:px-4 font-semibold transition-colors ${
                  isActive
                    ? 'border-accent text-text'
                    : 'border-transparent text-muted hover:text-text'
                }`
              }
            >
              {tab.label}
              <CountBadge badge={tab.badge} />
            </NavLink>
          </li>
        ))}
      </ul>
    </nav>
  );
}

/**
 * The header of signed-in pages: logo and tabs on the left, whatever you pass as `end` on the right
 * (balance, profile link, log out). On phones the tabs that show `always` get their own row.
 */
export function ShellHeader({
  logo,
  tabs,
  end,
}: {
  logo: ReactNode;
  tabs: ShellTab[];
  end?: ReactNode;
}) {
  const phoneTabs = tabs.filter((t) => (t.showFrom ?? 'always') === 'always');
  return (
    <header className="border-b border-border">
      <div className="flex h-16 items-center justify-between gap-4 px-4 md:px-7">
        <div className="flex h-full items-center gap-6">
          {logo}
          <Tabs tabs={tabs} className="hidden h-full sm:block" />
        </div>
        <div className="flex items-center gap-2 md:gap-3.5">{end}</div>
      </div>
      <Tabs tabs={phoneTabs} className="h-12 border-t border-border sm:hidden" />
    </header>
  );
}
