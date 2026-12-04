import { describe, expect, it } from 'vitest';
import { isBot, mixBots, styleName } from './setup';

describe('practice setup', () => {
  it('names styles from cautious to aggressive', () => {
    expect(styleName(0)).toBe('Cautious');
    expect(styleName(34)).toBe('Cautious');
    expect(styleName(50)).toBe('Balanced');
    expect(styleName(66)).toBe('Aggressive');
    expect(styleName(100)).toBe('Aggressive');
  });

  it('mixes each bot from the difficulties on offer, styles in steps of 5', () => {
    const values = [0.1, 0.33, 0.9, 0.999];
    let i = 0;
    const bots = mixBots(2, ['EASY', 'MEDIUM'], () => values[i++]);
    expect(bots).toEqual([
      { difficulty: 'EASY', style: 35 },
      { difficulty: 'MEDIUM', style: 100 },
    ]);
    expect(mixBots(3, [])).toEqual([]);
    for (const bot of mixBots(50, ['EASY'])) {
      expect(bot.style % 5).toBe(0);
      expect(bot.style).toBeGreaterThanOrEqual(0);
      expect(bot.style).toBeLessThanOrEqual(100);
    }
  });

  it('tells bots from people', () => {
    expect(isBot('bot-3')).toBe(true);
    expect(isBot('3f2a9c1e-0000-4000-8000-000000000001')).toBe(false);
  });
});
