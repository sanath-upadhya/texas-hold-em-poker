/**
 * The guided tours: a short walk through a page that points at one thing at a time and says
 * what it does. The server remembers which ones a player has finished or closed
 * (`UserResponse.toursSeen`), so the lobby tour starts by itself only once, after sign-up.
 *
 * A step points at the first visible element with its `data-tour` name; steps whose element
 * isn't on the page (no tables open, say) are left out. Step text is built from live values,
 * never hard-coded amounts.
 */

/** Ids the server knows (`user/Tour`). Only the ones in `TOURS` exist in the app so far. */
export type TourId = 'lobby' | 'table' | 'practice' | 'profile' | 'history' | 'leaderboard';

/** Live values the step text can use; any may still be loading. */
export interface TourValues {
  username?: string;
  balance?: number;
  /** The free top-up: below `threshold` chips in all, back up to `topUpTo`. */
  topUp?: { threshold: number; topUpTo: number };
  /** The first stake level in the lobby (the first Play button). */
  level?: { smallBlind: number; bigBlind: number; maxBuyIn: number };
  /** From `sm` up; phones have no ? button in the header. */
  wide: boolean;
}

export interface TourStep {
  /** `data-tour` names to point at, the first visible one wins. */
  targets: string[];
  title: string;
  body: (v: TourValues) => string;
}

export interface TourDefinition {
  id: TourId;
  /** The page it belongs to (the ? button shows there). */
  path: string;
  /** Name on the profile's Help card. */
  name: string;
  /** Text of the welcome card offered before the first step, when the tour starts by itself. */
  welcome: (v: TourValues) => string;
  steps: TourStep[];
}

const chipFormat = new Intl.NumberFormat('en-US');
const chips = (n: number) => chipFormat.format(n);

const LOBBY: TourDefinition = {
  id: 'lobby',
  path: '/lobby',
  name: 'Lobby tour',
  welcome: (v) =>
    `${v.balance === undefined ? 'You have free play chips' : `You have ${chips(v.balance)} play chips`} to start with. Want a quick look around? It takes about a minute, and you can stop at any step.`,
  steps: [
    {
      targets: ['balance'],
      title: 'Your chips',
      body: (v) =>
        'Play chips only, never real money. Buy-ins come out of this balance, and whatever you cash out goes back in.' +
        (v.topUp
          ? ` Below ${chips(v.topUp.threshold)} in all, you can top back up to ${chips(v.topUp.topUpTo)} for free once a day.`
          : ''),
    },
    {
      targets: ['speed'],
      title: 'Table speed',
      body: () =>
        'How long each player gets to make a move. The time bank is extra time for a hard decision, used only once your normal time runs out.',
    },
    {
      targets: ['play'],
      title: 'Play',
      body: (v) =>
        v.level
          ? `The quickest way in. Play seats you at the busiest table with a free seat at blinds ${chips(v.level.smallBlind)}/${chips(v.level.bigBlind)}, buying in with ${chips(v.level.maxBuyIn)} (or your whole balance if it's less).`
          : 'The quickest way in. Play seats you at the busiest table with a free seat at those blinds.',
    },
    {
      targets: ['table'],
      title: 'Pick a table yourself',
      body: () =>
        'Join opens a table so you can choose your seat and how much to buy in with. When a table is full, the button says Watch instead.',
    },
    {
      targets: ['private-tables'],
      title: 'Private tables',
      body: () =>
        'Open a table only your friends can see, then share its link or invite them by name. Got a code from a friend? Type it here to join.',
    },
    {
      targets: ['tab-practice'],
      title: 'Practice',
      body: () =>
        "Play against bots with free practice chips. Your balance is never touched, so it's the place to learn.",
    },
    {
      targets: ['tab-history'],
      title: 'History',
      body: () => "Every hand you've played, street by street, with what you won or lost.",
    },
    {
      targets: ['tab-leaderboard'],
      title: 'Leaderboard',
      body: () => 'The biggest winners this week, this month and of all time.',
    },
    {
      targets: ['tab-rules'],
      title: 'Rules',
      body: () => "New to Hold'em? How a hand is played and which hands win.",
    },
    {
      targets: ['profile'],
      title: 'Your profile',
      body: () =>
        'Pick an avatar, add friends, turn table chat on or off and change your password.',
    },
    {
      targets: ['tour-button', 'profile'],
      title: 'Need this again?',
      body: (v) =>
        v.wide
          ? 'Press ? at the top of the lobby to take this tour again.'
          : 'Open your profile and tap Lobby tour under Help to take this tour again.',
    },
  ],
};

export const TOURS: Partial<Record<TourId, TourDefinition>> = { lobby: LOBBY };

/** The tours the app has, in the order the profile's Help card lists them. */
export const TOUR_LIST: TourDefinition[] = [LOBBY];

/** The tour of the page at `pathname`, if it has one. */
export function tourForPath(pathname: string): TourDefinition | undefined {
  return TOUR_LIST.find((t) => t.path === pathname);
}

/**
 * True once the user finished or closed the tour (on any device). Not knowing (no user, or a
 * server from before tours) counts as seen, so a tour never starts by itself by mistake.
 */
export function hasSeen(user: { toursSeen?: string[] } | null | undefined, id: TourId): boolean {
  return user?.toursSeen ? user.toursSeen.includes(id) : true;
}

/**
 * The step to show after (`dir` 1) or before (`dir` -1) step `from`, skipping steps whose element
 * isn't on the page; -1 when there is none. `from` -1 with `dir` 1 finds the first.
 */
export function nextStep(
  steps: TourStep[],
  from: number,
  dir: 1 | -1,
  available: (step: TourStep) => boolean,
): number {
  for (let i = from + dir; i >= 0 && i < steps.length; i += dir) {
    if (available(steps[i])) return i;
  }
  return -1;
}
