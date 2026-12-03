import { Outlet } from 'react-router';
import { SiteFooter } from './SiteFooter';

/** Outermost frame for every route: the page fills the screen, the footer sits below it. */
export function SiteLayout() {
  return (
    <div className="flex min-h-dvh flex-col">
      <div className="flex flex-1 flex-col">
        <Outlet />
      </div>
      <SiteFooter />
    </div>
  );
}
