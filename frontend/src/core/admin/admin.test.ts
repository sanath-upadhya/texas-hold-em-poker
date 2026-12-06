import { describe, expect, it } from 'vitest';
import type { AdminActionResponse } from '../api/types';
import { actionDetail, chipAmountError, filterFromParam, signedChips } from './admin';

const action = (a: Partial<AdminActionResponse>): AdminActionResponse => ({
  id: 1,
  createdAt: '2026-12-05T19:42:00Z',
  admin: 'sanath',
  target: 'bob',
  action: 'LOCK',
  fromRole: null,
  toRole: null,
  amount: null,
  reason: null,
  detail: null,
  ...a,
});

describe('admin words', () => {
  it('signs chip amounts with a real minus', () => {
    expect(signedChips(5000)).toBe('+5,000');
    expect(signedChips(-30000)).toBe('−30,000');
  });

  it('describes what changed', () => {
    expect(actionDetail(action({ action: 'CHIP_ADJUSTMENT', amount: -250 }))).toBe('−250');
    expect(
      actionDetail(action({ action: 'ROLE_CHANGE', fromRole: 'PLAYER', toRole: 'ADMIN' })),
    ).toBe('Player → Admin');
    expect(actionDetail(action({ action: 'LOCK' }))).toBe('');
  });

  it('checks the chip amount', () => {
    expect(chipAmountError('5,000', false, 0)).toBeNull();
    expect(chipAmountError('0', false, 0)).toBe('Enter a whole number of chips above zero');
    expect(chipAmountError('1.5', false, 0)).toBe('Enter a whole number of chips above zero');
    expect(chipAmountError('1000001', false, 0)).toBe('At most 1,000,000 chips at a time');
    expect(chipAmountError('600', true, 500)).toBe('Their balance is only 500');
  });

  it('reads the filter from the URL', () => {
    expect(filterFromParam('locked')).toBe('locked');
    expect(filterFromParam('nope')).toBe('all');
  });
});
