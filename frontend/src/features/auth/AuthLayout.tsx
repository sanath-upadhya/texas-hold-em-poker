import type { ReactNode } from 'react';
import { Logo } from '../../ui/Logo';
import { PlayingCard } from '@sanath-upadhya/playing-cards';

/** Felt hero + form. Side by side on wide screens, stacked on phones. */
export function AuthLayout({ children }: { children: ReactNode }) {
  return (
    <div className="flex flex-1 flex-col md:flex-row">
      <section className="relative flex flex-col justify-between gap-6 rounded-b-[28px] bg-[radial-gradient(ellipse_at_50%_45%,var(--color-felt-light)_0%,var(--color-felt-dark)_62%,var(--color-felt-rail)_100%)] px-6 py-7 md:w-1/2 md:rounded-none md:p-14">
        <Logo className="text-lg md:text-[22px]" />
        {/* The fan is laid out at desktop size and scaled down as one unit on phones. */}
        <div
          className="relative mx-auto h-[159px] w-[211px] md:h-64 md:w-[340px]"
          aria-hidden="true"
        >
          <div className="absolute left-0 top-0 h-64 w-[340px] origin-top-left scale-[.62] md:scale-100">
            <div className="absolute left-0 top-8 -rotate-[14deg]">
              <PlayingCard code="As" size="lg" />
            </div>
            <div className="absolute left-[100px] top-3 rotate-2">
              <PlayingCard code="Kh" size="lg" />
            </div>
            <div className="absolute left-[200px] top-9 rotate-[16deg]">
              <PlayingCard faceDown size="lg" />
            </div>
          </div>
        </div>
        <div className="flex max-w-md flex-col gap-2.5">
          <h1 className="text-[26px] font-extrabold leading-tight tracking-tight md:text-[40px]">
            Pull up a chair.
          </h1>
          <p className="hidden text-[17px] leading-relaxed text-[#cfe3d6] md:block">
            No-limit Texas Hold'em with play chips. New players start with 50,000.
          </p>
        </div>
      </section>
      <main className="flex flex-1 items-start justify-center px-6 py-8 md:items-center">
        <div className="w-full max-w-[380px]">{children}</div>
      </main>
    </div>
  );
}
