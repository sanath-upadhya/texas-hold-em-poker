import { createStore } from 'zustand/vanilla';
import type { TourId } from './tours';

export interface ActiveTour {
  id: TourId;
  /** Index into the tour's steps; -1 = the welcome card. */
  step: number;
  /** The page it runs on: leaving the page ends it. */
  path: string;
}

export interface TourState {
  active: ActiveTour | null;
  /** Starts a tour on `path`, at the welcome card or straight at the first step (`step` 0). */
  start: (id: TourId, path: string, opts?: { welcome?: boolean }) => void;
  goTo: (step: number) => void;
  close: () => void;
}

/** Which tour is running and at which step. Independent of React. */
export function createTourStore() {
  return createStore<TourState>()((set) => ({
    active: null,
    start: (id, path, opts = {}) => set({ active: { id, path, step: opts.welcome ? -1 : 0 } }),
    goTo: (step) => set((s) => (s.active ? { active: { ...s.active, step } } : s)),
    close: () => set({ active: null }),
  }));
}

export type TourStore = ReturnType<typeof createTourStore>;
