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
  /** At a table: whether the player has a seat there, and whether it's a practice table. */
  table?: { seated: boolean; practice: boolean };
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
  /** The page it belongs to (the ? button shows there): a path, or a pattern for tables. */
  path: string | RegExp;
  /** Name on the profile's Help card. */
  name: string;
  /** The welcome card offered before the first step when the tour starts by itself. */
  welcome?: {
    eyebrow: (v: TourValues) => string;
    body: (v: TourValues) => string;
    /** How to take the tour again, under the buttons. */
    again: (v: TourValues) => string;
  };
  steps: TourStep[];
}

const chipFormat = new Intl.NumberFormat('en-US');
const chips = (n: number) => chipFormat.format(n);

const LOBBY: TourDefinition = {
  id: 'lobby',
  path: '/lobby',
  name: 'Lobby tour',
  welcome: {
    eyebrow: (v) => (v.username ? `Welcome, ${v.username}` : 'Welcome'),
    body: (v) =>
      `${v.balance === undefined ? 'You have free play chips' : `You have ${chips(v.balance)} play chips`} to start with. Want a quick look around? It takes about a minute, and you can stop at any step.`,
    again: (v) =>
      v.wide
        ? 'You can start it again from ? at the top.'
        : 'You can start it again from Help on your profile.',
  },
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
      targets: ['tab-coach'],
      title: 'Coach',
      body: () =>
        'Your style, the numbers winning players watch, and what to work on next, from your own hands. Only you can see it.',
    },
    {
      targets: ['tab-leaderboard'],
      title: 'Leaderboard',
      body: () => 'The biggest winners this week, this month and of all time.',
    },
    {
      targets: ['tab-rules', 'footer-rules'],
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
          ? 'Press ? at the top of any page for a tour of that page.'
          : 'Open your profile and tap Lobby tour under Help to take this tour again.',
    },
  ],
};

const TABLE: TourDefinition = {
  id: 'table',
  path: /^\/tables\/-?\d+$/,
  name: 'Table tour',
  welcome: {
    eyebrow: () => 'First time at a table?',
    body: () =>
      "Want a quick look at what's what? It takes under a minute. If it's your turn meanwhile, the tour steps aside until you've moved.",
    again: () => 'You can start it again from ? at the top.',
  },
  steps: [
    {
      targets: ['felt'],
      title: 'The table',
      body: (v) =>
        'Everyone at the table with their chips, the cards in the middle and the pot. The seat with the ring is the player to act, with their clock.' +
        (v.table && !v.table.seated
          ? ' Tap an empty seat to sit down and choose how much to buy in with.'
          : ''),
    },
    {
      targets: ['hero-cards'],
      title: 'Your cards',
      body: () =>
        'Only you see these two cards. Make your best five-card hand with the ones in the middle.',
    },
    {
      targets: ['your-move'],
      title: 'Your move',
      body: () =>
        "When it's your turn your clock starts and the buttons appear: Fold gives up the hand, Check or Call stays in, Bet or Raise puts in more. When the clock runs out your time bank takes over; when that runs out too, you check if you can, or fold.",
    },
    {
      targets: ['coach-switch'],
      title: 'Coach',
      body: () =>
        "On your turn the coach shows your chance of winning, what a call needs and the move it would make; tap Why? for the reasoning. After each move it tells you how it went. Turn it off here when you'd rather play on your own.",
    },
    {
      targets: ['chat'],
      title: 'Table chat',
      body: () =>
        'Talk to the table. Tap a name to mute someone; only you stop seeing their messages.',
    },
    {
      targets: ['last-hand'],
      title: 'Last hand',
      body: () =>
        'Look back at the hand that just finished, in a new tab, without leaving your seat.',
    },
    {
      targets: ['seat-buttons'],
      title: 'Taking a break',
      body: (v) =>
        v.table?.practice
          ? 'Sit out to skip hands and keep your seat. End practice closes this table.'
          : 'Sit out to skip hands and keep your seat. Leave after this hand stands you up when the hand ends, and your chips go back to your balance.',
    },
    {
      targets: ['back'],
      title: 'Leaving',
      body: (v) =>
        v.table?.practice
          ? 'Back to the practice page. Your practice table keeps running for a while, so you can come back to it.'
          : "Back to the lobby. If you're in a hand, you're asked first, so you never leave by accident.",
    },
  ],
};

const PRACTICE: TourDefinition = {
  id: 'practice',
  path: '/practice',
  name: 'Practice tour',
  steps: [
    {
      targets: ['practice-bots'],
      title: 'Bots',
      body: () => 'How many bots sit with you. More bots means more hands to beat.',
    },
    {
      targets: ['practice-difficulty'],
      title: 'Difficulty',
      body: () =>
        'Easy bots play by simple rules. Medium and Hard work out their odds, and Hard also thinks about what you might be holding.',
    },
    {
      targets: ['practice-style'],
      title: 'Style',
      body: () => 'From cautious to aggressive: how often the bots bet, raise and bluff.',
    },
    {
      targets: ['practice-blinds'],
      title: 'Blinds',
      body: () =>
        'The stakes. Everyone starts with the same stack of practice chips, and you can rebuy for free if you run out.',
    },
    {
      targets: ['practice-clock'],
      title: 'Clock',
      body: () => 'How long each move may take. With no clock you can take as long as you like.',
    },
    {
      targets: ['practice-lineup'],
      title: 'Your opponents',
      body: () => 'The bots you will play. Mix em up gives each one its own difficulty and style.',
    },
    {
      targets: ['practice-start'],
      title: 'Start practice',
      body: () =>
        'Deals you in with practice chips. Your real chip balance is never touched. These hands stay off the leaderboard; you find them under History › Practice for 90 days.',
    },
  ],
};

const PROFILE: TourDefinition = {
  id: 'profile',
  path: '/profile',
  name: 'Profile tour',
  steps: [
    {
      targets: ['profile-details'],
      title: 'Your details',
      body: () => 'Your name, email, chips and when you joined. Change your password here.',
    },
    {
      targets: ['profile-friends'],
      title: 'Friends',
      body: () =>
        'Find players by name, send friend requests and see who is online. Appear offline hides your status from your friends.',
    },
    {
      targets: ['profile-invite'],
      title: 'Invite friends',
      body: () =>
        "Your own invite link for friends who don't play yet. Whoever signs up through it becomes your friend.",
    },
    {
      targets: ['profile-chat'],
      title: 'Table chat',
      body: () => "Turn table chat on or off, and manage the players you've muted.",
    },
    {
      targets: ['profile-avatar'],
      title: 'Avatar',
      body: () => 'Pick how other players see you at the table.',
    },
    {
      targets: ['profile-help'],
      title: 'Help',
      body: () => 'Take any tour again.',
    },
    {
      targets: ['profile-delete'],
      title: 'Delete account',
      body: () => 'Deletes your account for good. It asks for your password first.',
    },
  ],
};

const HISTORY: TourDefinition = {
  id: 'history',
  path: '/history',
  name: 'History tour',
  steps: [
    {
      targets: ['history-stats'],
      title: 'Your totals',
      body: () =>
        'Hands played, hands won and chips won or lost, across all your real-table hands. Switch to Practice for your practice hands.',
    },
    {
      targets: ['history-hand', 'history-empty'],
      title: 'Your hands',
      body: () =>
        'Newest first, with your cards and what you won or lost. Open a hand to replay it street by street.',
    },
  ],
};

const LEADERBOARD: TourDefinition = {
  id: 'leaderboard',
  path: '/leaderboard',
  name: 'Leaderboard tour',
  steps: [
    {
      targets: ['leaderboard-period'],
      title: 'Period',
      body: () =>
        'This week, this month or all time. The line beside it says when the period starts over.',
    },
    {
      targets: ['leaderboard-you'],
      title: 'Your spot',
      body: () => "Where you rank and how many chips you've won or lost in this period.",
    },
    {
      targets: ['leaderboard-ranks'],
      title: 'The rankings',
      body: () =>
        'Players ranked by chips won at the public tables. Practice and private-table hands do not count.',
    },
  ],
};

export const TOURS: Partial<Record<TourId, TourDefinition>> = {
  lobby: LOBBY,
  table: TABLE,
  practice: PRACTICE,
  profile: PROFILE,
  history: HISTORY,
  leaderboard: LEADERBOARD,
};

/** The tours the app has, in the order the profile's Help card lists them. */
export const TOUR_LIST: TourDefinition[] = [LOBBY, TABLE, PRACTICE, PROFILE, HISTORY, LEADERBOARD];

/** The tour of the page at `pathname`, if it has one. */
export function tourForPath(pathname: string): TourDefinition | undefined {
  return TOUR_LIST.find((t) =>
    typeof t.path === 'string' ? t.path === pathname : t.path.test(pathname),
  );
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
