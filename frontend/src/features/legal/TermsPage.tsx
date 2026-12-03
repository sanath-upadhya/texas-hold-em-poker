import type { ReactNode } from 'react';
import { Link } from 'react-router';
import { Logo } from '../../ui/Logo';

const LAST_UPDATED = 'December 3, 2026';

function Section({ id, title, children }: { id: string; title: string; children: ReactNode }) {
  return (
    <section aria-labelledby={id} className="flex flex-col gap-2">
      <h2 id={id} className="text-lg font-bold">
        {title}
      </h2>
      <div className="flex flex-col gap-2 leading-relaxed text-text-2">{children}</div>
    </section>
  );
}

/**
 * Terms and Conditions. Public, so signed-out visitors can read it from the login footer.
 * The text is a placeholder until the real terms are written.
 */
export function TermsPage() {
  return (
    <>
      <header className="flex h-16 items-center border-b border-border px-4 md:px-7">
        <Link to="/lobby" aria-label="Hold'em home" className="inline-flex min-h-11 items-center">
          <Logo className="text-[17px]" />
        </Link>
      </header>
      <main className="mx-auto flex w-full max-w-3xl flex-col gap-6 px-4 py-8 md:px-7 md:py-10">
        <div className="flex flex-col gap-2">
          <h1 className="text-[28px] font-extrabold tracking-tight md:text-[34px]">
            Terms and Conditions
          </h1>
          <p className="text-sm text-muted">Last updated: {LAST_UPDATED}</p>
        </div>
        <p
          role="note"
          className="rounded-lg border border-accent/40 bg-surface px-4 py-3 text-sm text-text-2"
        >
          This is placeholder text. The full terms will be published before launch.
        </p>
        <Section id="terms-acceptance" title="1. Accepting these terms">
          <p>
            By creating an account or using Hold'em, you agree to these terms. If you don't agree,
            please don't use the site.
          </p>
        </Section>
        <Section id="terms-play-chips" title="2. Play chips only">
          <p>
            Hold'em is a free game played with play chips. Chips have no cash value, can't be
            bought, sold or exchanged for money or prizes, and no real-money gambling takes place.
          </p>
        </Section>
        <Section id="terms-account" title="3. Your account">
          <p>
            Keep your login details private. You're responsible for what happens on your account.
            One account per person.
          </p>
        </Section>
        <Section id="terms-conduct" title="4. Fair play and conduct">
          <p>
            Don't cheat, collude, use bots or exploit bugs, and treat other players with respect. We
            may suspend accounts that break these rules.
          </p>
        </Section>
        <Section id="terms-changes" title="5. Changes to these terms">
          <p>
            We may update these terms. When we do, we'll change the date at the top of this page.
          </p>
        </Section>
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
