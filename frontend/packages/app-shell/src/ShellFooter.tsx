import type { ReactNode } from 'react';
import { Link } from 'react-router';
import type { FooterLink } from './core/shell.ts';

export interface SocialLink {
  label: string;
  href: string;
  icon: ReactNode;
}

const LINK = 'inline-flex min-h-11 items-center underline-offset-4 hover:text-text hover:underline';

/** The footer: social links (new tab) on the left, page links and a note (copyright) on the right. */
export function ShellFooter({
  social = [],
  links = [],
  note,
}: {
  social?: SocialLink[];
  links?: FooterLink[];
  note?: ReactNode;
}) {
  return (
    <footer className="border-t border-border px-4 py-5 md:px-7">
      <div className="flex flex-col items-center gap-3 sm:flex-row sm:justify-between">
        <ul aria-label="Social media" className="flex items-center gap-1">
          {social.map((link) => (
            <li key={link.href}>
              <a
                href={link.href}
                target="_blank"
                rel="noopener noreferrer"
                aria-label={`${link.label} (opens in a new tab)`}
                title={link.label}
                className="grid size-11 place-items-center rounded-lg text-muted transition-colors hover:bg-surface hover:text-text"
              >
                {link.icon}
              </a>
            </li>
          ))}
        </ul>
        <div className="flex flex-wrap items-center justify-center gap-x-4 text-sm text-muted">
          {links.map((link) => (
            <Link
              key={link.to}
              to={link.to}
              data-tour={link.tour}
              className={link.only === 'phone' ? `${LINK} sm:hidden` : LINK}
            >
              {link.label}
            </Link>
          ))}
          {note !== undefined && <span>{note}</span>}
        </div>
      </div>
    </footer>
  );
}
