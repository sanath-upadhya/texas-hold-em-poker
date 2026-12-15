import { describe, expect, it } from 'vitest';
import { cardName, SUIT_SYMBOL } from './cards.ts';

describe('cardName', () => {
  it('names number and court cards', () => {
    expect(cardName('Td')).toBe('Ten of diamonds');
    expect(cardName('As')).toBe('Ace of spades');
    expect(cardName('7c')).toBe('7 of clubs');
  });

  it('has a symbol for every suit', () => {
    expect(Object.values(SUIT_SYMBOL)).toEqual(['♠', '♥', '♦', '♣']);
  });
});
