/** From which screen size a tab or link shows (Tailwind's `sm` = 640 px, `lg` = 1024 px). */
export type ShowFrom = 'always' | 'sm' | 'lg';

/** A count shown on a tab or the profile link, with the words screen readers hear. */
export interface ShellBadge {
  count: number;
  /** For example "2 invites"; read after the tab's name. */
  label: string;
}

/** One tab in the header. */
export interface ShellTab {
  /** The route, for example `/lobby`. */
  to: string;
  label: string;
  /**
   * `always` (the default) also puts it in the phone row under the header; `sm` and `lg` show it
   * only in the header row from that size up.
   */
  showFrom?: ShowFrom;
  badge?: ShellBadge;
}

/** A link on the right of the footer. */
export interface FooterLink {
  to: string;
  label: string;
  /** `phone` = only below `sm`, for a page that has a header tab on wider screens. */
  only?: 'phone';
  /** A `data-tour` name, for guided tours that point at it. */
  tour?: string;
}

/** "1 invite" / "3 invites". */
export function countLabel(count: number, one: string, many: string): string {
  return count === 1 ? `1 ${one}` : `${count} ${many}`;
}

/** The `data-tour` name of a tab: `tab-` + its route without the slash (`/lobby` = `tab-lobby`). */
export function tabTourName(to: string): string {
  return `tab-${to.replace(/^\//, '').replaceAll('/', '-')}`;
}
