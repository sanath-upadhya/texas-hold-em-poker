import type { Avatar, BotDifficulty, PracticeBotRequest } from '../api/types';

/** A bot's style: 0 is the most cautious, 100 the most aggressive. */
export const BALANCED_STYLE = 50;

/** Cautious, Balanced or Aggressive, for a style from 0 to 100. */
export function styleName(style: number): string {
  if (style < 35) return 'Cautious';
  if (style > 65) return 'Aggressive';
  return 'Balanced';
}

/**
 * The names and avatars the server gives the first bots at a new practice table, in seat order,
 * so the setup screen can show who you'll play.
 */
export const BOT_LINEUP: { name: string; avatar: Avatar }[] = [
  { name: 'Ace', avatar: 'SHARK' },
  { name: 'Nova', avatar: 'FOX' },
  { name: 'Rio', avatar: 'OWL' },
  { name: 'Maverick', avatar: 'BEAR' },
  { name: 'Dot', avatar: 'PANDA' },
  { name: 'Lucky', avatar: 'FROG' },
  { name: 'Blaze', avatar: 'CAT' },
  { name: 'Pip', avatar: 'PENGUIN' },
];

/**
 * Mix em up: a random difficulty (from those that can be picked) and a random style for each
 * bot. Styles go in steps of 5, like the slider.
 */
export function mixBots(
  count: number,
  difficulties: BotDifficulty[],
  random: () => number = Math.random,
): PracticeBotRequest[] {
  if (difficulties.length === 0) return [];
  return Array.from({ length: count }, () => ({
    difficulty: difficulties[Math.floor(random() * difficulties.length)],
    style: Math.round((random() * 100) / 5) * 5,
  }));
}

/** True if this seat belongs to a practice bot (the server names them bot-…). */
export function isBot(playerId: string): boolean {
  return playerId.startsWith('bot-');
}
