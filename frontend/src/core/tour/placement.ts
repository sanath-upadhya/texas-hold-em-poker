/** Where a tour's card goes, given the spotlit element. Pure, so it can be tested without a DOM. */

export interface Box {
  left: number;
  top: number;
  width: number;
  height: number;
}

export type CardPlacement =
  /** Next to the element (from `sm` up). */
  | { kind: 'popover'; left: number; top: number; width: number }
  /** A sheet across the screen on phones, at the edge away from the element. */
  | { kind: 'sheet'; edge: 'top' | 'bottom' }
  /** No element (the welcome card). */
  | { kind: 'center'; wide: boolean };

export const CARD_WIDTH = 340;
/** Space between the spotlight's edge and the card, and between the card and the screen edge. */
const GAP = 14;
const MARGIN = 12;
/** The spotlight is drawn this much outside the element. */
export const SPOTLIGHT_PADDING = 6;

/**
 * Below the element if the card fits there, else above it, else whichever side has more room;
 * centred on the element and kept inside the screen. Phones (`wide` false) get a sheet at the
 * edge opposite the element.
 */
export function placeCard(
  target: Box | null,
  viewport: { width: number; height: number },
  cardHeight: number,
  wide: boolean,
): CardPlacement {
  if (!target) return { kind: 'center', wide };
  if (!wide) {
    const middle = target.top + target.height / 2;
    return { kind: 'sheet', edge: middle > viewport.height / 2 ? 'top' : 'bottom' };
  }
  const width = Math.min(CARD_WIDTH, viewport.width - MARGIN * 2);
  const left = clamp(
    target.left + target.width / 2 - width / 2,
    MARGIN,
    viewport.width - width - MARGIN,
  );
  const below = target.top + target.height + SPOTLIGHT_PADDING + GAP;
  const above = target.top - SPOTLIGHT_PADDING - GAP - cardHeight;
  const fitsBelow = below + cardHeight <= viewport.height - MARGIN;
  const fitsAbove = above >= MARGIN;
  const roomBelow = viewport.height - below;
  const roomAbove = target.top;
  const top =
    fitsBelow || (!fitsAbove && roomBelow >= roomAbove)
      ? Math.min(below, viewport.height - cardHeight - MARGIN)
      : Math.max(above, MARGIN);
  return { kind: 'popover', left, top, width };
}

/**
 * Whether the element needs scrolling into view: partly hidden behind the header (`topInset`) or
 * the bottom of the screen (`bottomInset`, where a phone's sheet sits).
 */
export function needsScroll(
  target: Box,
  viewportHeight: number,
  topInset: number,
  bottomInset: number,
): boolean {
  return target.top < topInset || target.top + target.height > viewportHeight - bottomInset;
}

function clamp(value: number, min: number, max: number): number {
  return Math.max(min, Math.min(value, max));
}
