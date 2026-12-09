import { describe, expect, it } from 'vitest';
import { needsScroll, placeCard } from './placement';

const screen = { width: 1280, height: 800 };

describe('placeCard', () => {
  it('puts the card below the element, centred on it', () => {
    const p = placeCard({ left: 600, top: 100, width: 80, height: 40 }, screen, 200, true);
    expect(p).toEqual({ kind: 'popover', left: 470, top: 160, width: 340 });
  });

  it('puts it above when it does not fit below', () => {
    const p = placeCard({ left: 600, top: 650, width: 80, height: 40 }, screen, 200, true);
    expect(p).toEqual({ kind: 'popover', left: 470, top: 430, width: 340 });
  });

  it('keeps it on the screen near the edges', () => {
    const p = placeCard({ left: 1240, top: 10, width: 30, height: 30 }, screen, 200, true);
    expect(p).toMatchObject({ kind: 'popover', left: 1280 - 340 - 12 });
  });

  it('uses a sheet at the far edge on phones', () => {
    const phone = { width: 390, height: 844 };
    expect(placeCard({ left: 10, top: 100, width: 50, height: 50 }, phone, 200, false)).toEqual({
      kind: 'sheet',
      edge: 'bottom',
    });
    expect(placeCard({ left: 10, top: 600, width: 50, height: 50 }, phone, 200, false)).toEqual({
      kind: 'sheet',
      edge: 'top',
    });
  });

  it('centres a card with no element', () => {
    expect(placeCard(null, screen, 200, true)).toEqual({ kind: 'center', wide: true });
  });
});

describe('needsScroll', () => {
  it('scrolls only when the element is partly off the screen', () => {
    expect(needsScroll({ left: 0, top: 100, width: 10, height: 50 }, 800, 12, 12)).toBe(false);
    expect(needsScroll({ left: 0, top: 5, width: 10, height: 50 }, 800, 12, 12)).toBe(true);
    expect(needsScroll({ left: 0, top: 760, width: 10, height: 50 }, 800, 12, 12)).toBe(true);
  });
});
