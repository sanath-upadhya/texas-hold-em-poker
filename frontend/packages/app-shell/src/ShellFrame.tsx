import type { ReactNode } from 'react';
import { Outlet } from 'react-router';

/** Outermost route element: the page fills the screen and the footer sits below it. */
export function ShellFrame({ footer }: { footer?: ReactNode }) {
  return (
    <div className="flex min-h-dvh flex-col">
      <div className="flex flex-1 flex-col">
        <Outlet />
      </div>
      {footer}
    </div>
  );
}
