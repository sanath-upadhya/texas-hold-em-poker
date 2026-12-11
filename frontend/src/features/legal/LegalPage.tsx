import type { ReactNode } from 'react';
import { Link } from 'react-router';
import { CONTACT_EMAIL, LEGAL_LAST_UPDATED } from '../../core/legal/legal';
import { Logo } from '../../ui/Logo';

/** A numbered part of a legal page, with its own heading for screen readers. */
export function Section({
  id,
  title,
  children,
}: {
  id: string;
  title: string;
  children: ReactNode;
}) {
  return (
    <section aria-labelledby={id} className="flex flex-col gap-2">
      <h2 id={id} className="text-lg font-bold">
        {title}
      </h2>
      <div className="flex flex-col gap-2 leading-relaxed text-text-2">{children}</div>
    </section>
  );
}

/** A plain bulleted list in a section. */
export function List({ children }: { children: ReactNode }) {
  return <ul className="flex list-disc flex-col gap-1.5 pl-5">{children}</ul>;
}

/** The contact address as a mail link, or a note that it's coming while there's none yet. */
export function ContactEmail() {
  if (!CONTACT_EMAIL) return <span>(contact email address coming soon)</span>;
  return (
    <a
      href={`mailto:${CONTACT_EMAIL}`}
      className="font-semibold text-accent underline-offset-4 hover:text-accent-hover hover:underline"
    >
      {CONTACT_EMAIL}
    </a>
  );
}

/** An in-text link to another page of the site. */
export function PageLink({ to, children }: { to: string; children: ReactNode }) {
  return (
    <Link
      to={to}
      className="font-semibold text-accent underline-offset-4 hover:text-accent-hover hover:underline"
    >
      {children}
    </Link>
  );
}

/** Terms and Privacy: public pages, readable signed in or out (linked from the footer). */
export function LegalPage({ title, children }: { title: string; children: ReactNode }) {
  return (
    <>
      <header className="flex h-16 items-center border-b border-border px-4 md:px-7">
        <Link to="/lobby" aria-label="Hold'em home" className="inline-flex min-h-11 items-center">
          <Logo className="text-[17px]" />
        </Link>
      </header>
      <main className="mx-auto flex w-full max-w-3xl flex-col gap-6 px-4 py-8 md:px-7 md:py-10">
        <div className="flex flex-col gap-2">
          <h1 className="text-[28px] font-extrabold tracking-tight md:text-[34px]">{title}</h1>
          <p className="text-sm text-muted">Last updated: {LEGAL_LAST_UPDATED}</p>
        </div>
        {children}
        <Link
          to="/lobby"
          className="inline-flex min-h-11 items-center self-start font-semibold text-accent hover:text-accent-hover"
        >
          Back to Hold'em
        </Link>
      </main>
    </>
  );
}
