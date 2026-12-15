// No React here: card codes for any JavaScript app, including the planned mobile app's shared code.

/** Spades, hearts, diamonds, clubs: the second character of a card code. */
export type Suit = 's' | 'h' | 'd' | 'c';

export const SUIT_SYMBOL: Record<Suit, string> = { s: '♠', h: '♥', d: '♦', c: '♣' };
export const SUIT_NAME: Record<Suit, string> = {
  s: 'spades',
  h: 'hearts',
  d: 'diamonds',
  c: 'clubs',
};
const RANK_NAME: Record<string, string> = { A: 'Ace', K: 'King', Q: 'Queen', J: 'Jack', T: 'Ten' };

/** `"Td"` → `"Ten of diamonds"` (two-character codes: rank `2`–`9`, `T`, `J`, `Q`, `K`, `A`, then suit). */
export function cardName(code: string): string {
  const rank = code[0];
  return `${RANK_NAME[rank] ?? rank} of ${SUIT_NAME[code[1] as Suit]}`;
}
