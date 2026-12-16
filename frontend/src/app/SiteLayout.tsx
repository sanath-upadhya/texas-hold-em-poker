import { ShellFrame } from '@sanath-upadhya/app-shell';
import { SiteFooter } from './SiteFooter';

/** Outermost frame for every route: the page fills the screen, the footer sits below it. */
export function SiteLayout() {
  return <ShellFrame footer={<SiteFooter />} />;
}
