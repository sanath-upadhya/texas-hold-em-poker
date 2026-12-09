import { useMutation, useQuery } from '@tanstack/react-query';
import { useCallback, useEffect, useLayoutEffect, useRef, useState } from 'react';
import { useLocation } from 'react-router';
import { useServices, useTour } from '../../app/services';
import {
  needsScroll,
  placeCard,
  SPOTLIGHT_PADDING,
  type Box,
  type CardPlacement,
} from '../../core/tour/placement';
import { nextStep, TOURS, type TourStep, type TourValues } from '../../core/tour/tours';

const WIDE = '(min-width: 640px)';
/** How long a step waits for its element to appear before it's left out. */
const LOAD_WAIT_MS = 1500;

/** The first visible element a step points at (`data-tour`), if it's on the page. */
function findTarget(step: TourStep): HTMLElement | null {
  for (const name of step.targets) {
    for (const el of document.querySelectorAll<HTMLElement>(`[data-tour="${name}"]`)) {
      // Hidden by a breakpoint (display: none) = not there. Without checkVisibility (jsdom), shown.
      if (typeof el.checkVisibility !== 'function' || el.checkVisibility()) return el;
    }
  }
  return null;
}

const isAvailable = (step: TourStep) => findTarget(step) !== null;

function useWide(): boolean {
  const query = typeof window.matchMedia === 'function' ? window.matchMedia(WIDE) : null;
  const [wide, setWide] = useState(query?.matches ?? true);
  useEffect(() => {
    if (!query) return;
    const update = () => setWide(query.matches);
    query.addEventListener('change', update);
    return () => query.removeEventListener('change', update);
  }, [query]);
  return wide;
}

/**
 * The running guided tour: dims the page, spotlights one element at a time and explains it in a
 * card with Back, Next and Skip tour (Esc closes it too). Finishing or closing it tells the server,
 * so a tour that starts by itself does so once per account. Leaving the page ends it.
 */
export function TourOverlay({
  extra,
  paused = false,
}: {
  /** Values the page adds for the step text (the table tour's seat and practice flag). */
  extra?: Partial<TourValues>;
  /** Steps aside without ending the tour (while it's the player's turn on the clock). */
  paused?: boolean;
}) {
  const active = useTour((s) => s.active);
  if (!active || paused) return null;
  const tour = TOURS[active.id];
  if (!tour) return null;
  return <RunningTour key={`${active.id}-${active.path}`} extra={extra} />;
}

function RunningTour({ extra }: { extra?: Partial<TourValues> }) {
  const { api, queryClient, tour: store } = useServices();
  const active = useTour((s) => s.active)!;
  const goTo = useTour((s) => s.goTo);
  const close = useTour((s) => s.close);
  const tour = TOURS[active.id]!;
  const { pathname } = useLocation();
  const wide = useWide();

  const me = useQuery({ queryKey: ['me'], queryFn: api.me });
  const topUp = useQuery({ queryKey: ['top-up'], queryFn: api.topUpStatus });
  const levels = useQuery({
    queryKey: ['levels'],
    queryFn: api.levels,
    enabled: active.id === 'lobby',
  });
  const level = levels.data?.[0];
  const values: TourValues = {
    username: me.data?.username,
    balance: me.data?.chipBalance,
    topUp: topUp.data,
    level,
    wide,
    ...extra,
  };

  const seen = useMutation({
    mutationFn: () => api.markTourSeen(tour.id),
    onSuccess: (user) => queryClient.setQueryData(['me'], user),
  });
  const { mutate: markSeen } = seen;
  const finish = useCallback(() => {
    markSeen();
    close();
  }, [markSeen, close]);

  // Leaving the page ends the tour (one started from another page, like the profile's Help card,
  // waits until its page opens). One left at the welcome card (say, an invite link took the
  // player straight on) isn't counted as seen.
  const arrived = useRef(false);
  useEffect(() => {
    if (pathname === active.path) {
      arrived.current = true;
      return;
    }
    if (!arrived.current) return;
    if (store.getState().active?.step !== -1) markSeen();
    close();
  }, [pathname, active.path, store, markSeen, close]);

  const welcome = active.step < 0 ? tour.welcome : undefined;
  const step = welcome ? undefined : tour.steps[active.step];
  const available = tour.steps.flatMap((s, i) => (isAvailable(s) ? [i] : []));
  const position = available.indexOf(active.step) + 1;

  const next = () => {
    const to = nextStep(tour.steps, active.step, 1, isAvailable);
    if (to < 0) finish();
    else goTo(to);
  };
  const back = () => {
    const to = nextStep(tour.steps, active.step, -1, isAvailable);
    if (to >= 0) goTo(to);
  };

  // The spotlit element's box, kept current while the page scrolls or resizes.
  const [box, setBox] = useState<Box | null>(null);
  // A page may still be loading what a step points at (the tour started as it opened): look
  // again for a moment before leaving the step out.
  const [retry, setRetry] = useState(0);
  const lookingSince = useRef<{ step: number; at: number } | null>(null);
  useLayoutEffect(() => {
    if (!step) {
      // Started at the welcome card of a tour that has none: straight to its first step.
      if (active.step < 0 && !tour.welcome) {
        const to = nextStep(tour.steps, -1, 1, isAvailable);
        if (to < 0) finish();
        else goTo(to);
      }
      return;
    }
    const el = findTarget(step);
    if (!el) {
      const now = Date.now();
      if (lookingSince.current?.step !== active.step) {
        lookingSince.current = { step: active.step, at: now };
      }
      if (now - lookingSince.current.at < LOAD_WAIT_MS) {
        const timer = setTimeout(() => setRetry((r) => r + 1), 100);
        return () => clearTimeout(timer);
      }
      // Not on the page (no tables open, say): on to the next step there is.
      const to = nextStep(tour.steps, active.step, 1, isAvailable);
      if (to < 0) finish();
      else goTo(to);
      return;
    }
    const measure = () => {
      const r = el.getBoundingClientRect();
      setBox({ left: r.left, top: r.top, width: r.width, height: r.height });
    };
    if (needsScroll(el.getBoundingClientRect(), window.innerHeight, 12, 12)) {
      el.scrollIntoView?.({ block: 'center' });
    }
    measure();
    let frame = 0;
    const onChange = () => {
      cancelAnimationFrame(frame);
      frame = requestAnimationFrame(measure);
    };
    window.addEventListener('scroll', onChange, true);
    window.addEventListener('resize', onChange);
    return () => {
      cancelAnimationFrame(frame);
      window.removeEventListener('scroll', onChange, true);
      window.removeEventListener('resize', onChange);
    };
  }, [step, active.step, tour.steps, tour.welcome, goTo, finish, retry]);

  // The card's height decides whether it fits below the element.
  const card = useRef<HTMLDivElement>(null);
  const [cardHeight, setCardHeight] = useState(220);
  useLayoutEffect(() => {
    if (card.current) setCardHeight(card.current.offsetHeight);
  }, [active.step, wide, box?.width]);

  // Focus the main button on every step, and keep Tab inside the card.
  const primary = useRef<HTMLButtonElement>(null);
  useEffect(() => primary.current?.focus(), [active.step]);
  const onKeyDown = (e: React.KeyboardEvent) => {
    if (e.key === 'Escape') {
      e.preventDefault();
      finish();
    } else if (e.key === 'Tab' && card.current) {
      const buttons = [...card.current.querySelectorAll<HTMLElement>('button')];
      const first = buttons[0];
      const last = buttons[buttons.length - 1];
      if (e.shiftKey && document.activeElement === first) {
        e.preventDefault();
        last?.focus();
      } else if (!e.shiftKey && document.activeElement === last) {
        e.preventDefault();
        first?.focus();
      }
    }
  };

  const placement = placeCard(
    welcome ? null : box,
    { width: window.innerWidth, height: window.innerHeight },
    cardHeight,
    wide,
  );
  if (!welcome && !box) return null;
  const isLast = !welcome && nextStep(tour.steps, active.step, 1, isAvailable) < 0;

  return (
    <div className="fixed inset-0 z-50" onKeyDown={onKeyDown}>
      {box && !welcome ? (
        <div
          aria-hidden="true"
          data-testid="tour-spotlight"
          className="pointer-events-none fixed rounded-[14px] outline-2 outline-accent transition-[left,top,width,height] duration-200"
          style={{
            left: box.left - SPOTLIGHT_PADDING,
            top: box.top - SPOTLIGHT_PADDING,
            width: box.width + SPOTLIGHT_PADDING * 2,
            height: box.height + SPOTLIGHT_PADDING * 2,
            boxShadow: '0 0 0 9999px var(--color-tour-scrim)',
          }}
        />
      ) : (
        <div aria-hidden="true" className="fixed inset-0 bg-tour-scrim" />
      )}
      <div
        ref={card}
        role="dialog"
        aria-modal="true"
        aria-labelledby="tour-title"
        aria-describedby="tour-body"
        className="fixed flex flex-col gap-3 rounded-2xl border border-border bg-surface-2 p-5 shadow-[0_20px_50px_rgba(0,0,0,.55)]"
        style={cardStyle(placement)}
      >
        {welcome ? (
          <>
            <p className="text-[13px] font-semibold uppercase tracking-[.08em] text-accent">
              {welcome.eyebrow(values)}
            </p>
            <h2 id="tour-title" className="text-xl font-bold">
              Take a quick tour?
            </h2>
            <p id="tour-body" className="text-[15px] text-text-2">
              {welcome.body(values)}
            </p>
            <div className="mt-1 flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
              <button
                type="button"
                onClick={finish}
                className="min-h-11 rounded-[10px] border border-border px-4 text-[15px] font-semibold text-text-2 hover:bg-surface"
              >
                Not now
              </button>
              <button
                ref={primary}
                type="button"
                onClick={next}
                className="min-h-11 rounded-[10px] bg-accent px-5 text-[15px] font-bold text-on-accent hover:bg-accent-hover"
              >
                Show me around
              </button>
            </div>
            <p className="text-[12px] text-muted">{welcome.again(values)}</p>
          </>
        ) : (
          step && (
            <>
              <div className="flex items-center justify-between gap-3">
                <h2 id="tour-title" className="text-lg font-bold">
                  {step.title}
                </h2>
                <span className="shrink-0 text-[12px] font-semibold text-muted">
                  {position} of {available.length}
                </span>
              </div>
              <p id="tour-body" className="text-[15px] text-text-2">
                {step.body(values)}
              </p>
              <div className="flex items-center justify-between gap-2">
                {isLast ? (
                  <span />
                ) : (
                  <button
                    type="button"
                    onClick={finish}
                    className="min-h-11 px-1 text-[14px] font-semibold text-muted hover:text-text"
                  >
                    Skip tour
                  </button>
                )}
                <div className="flex gap-2">
                  {position > 1 && (
                    <button
                      type="button"
                      onClick={back}
                      className="min-h-11 rounded-[10px] border border-border px-4 text-[15px] font-semibold text-text-2 hover:bg-surface"
                    >
                      Back
                    </button>
                  )}
                  <button
                    ref={primary}
                    type="button"
                    onClick={next}
                    className="min-h-11 rounded-[10px] bg-accent px-5 text-[15px] font-bold text-on-accent hover:bg-accent-hover"
                  >
                    {isLast ? 'Done' : 'Next'}
                  </button>
                </div>
              </div>
            </>
          )
        )}
      </div>
    </div>
  );
}

function cardStyle(placement: CardPlacement): React.CSSProperties {
  switch (placement.kind) {
    case 'popover':
      return { left: placement.left, top: placement.top, width: placement.width };
    case 'sheet':
      return placement.edge === 'top'
        ? { left: 12, right: 12, top: 'calc(12px + env(safe-area-inset-top))' }
        : { left: 12, right: 12, bottom: 'calc(16px + env(safe-area-inset-bottom))' };
    case 'center':
      return placement.wide
        ? { left: '50%', top: '50%', transform: 'translate(-50%, -50%)', width: 400 }
        : { left: 12, right: 12, bottom: 'calc(16px + env(safe-area-inset-bottom))' };
  }
}
