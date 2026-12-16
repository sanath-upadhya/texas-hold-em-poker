import type { ShellBadge } from './core/shell.ts';

/**
 * A count after a tab's name: the number from `sm` up, a dot on phones (where the tabs leave no
 * room for more). The words are in the tab's name for screen readers.
 */
export function CountBadge({ badge }: { badge?: ShellBadge }) {
  if (!badge || badge.count <= 0) return null;
  return (
    <>
      <span className="sr-only">, {badge.label}</span>
      <span
        aria-hidden="true"
        className="ml-1 inline-block size-2 shrink-0 rounded-full bg-accent sm:ml-1.5 sm:inline-grid sm:size-auto sm:min-w-5 sm:place-items-center sm:px-1.5 sm:text-[12px] sm:font-bold sm:leading-5 sm:text-on-accent"
      >
        <span className="hidden sm:inline">{badge.count}</span>
      </span>
    </>
  );
}
