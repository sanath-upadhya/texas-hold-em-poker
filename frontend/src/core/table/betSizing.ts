import type { LegalActionsResponse, TableStateResponse } from '../api/types';

export interface BetPreset {
  label: string;
  /** The total to bet or raise to. */
  amount: number;
}

function clamp(value: number, legal: LegalActionsResponse) {
  return Math.min(legal.maxRaiseTo, Math.max(legal.minRaiseTo, Math.round(value)));
}

/**
 * Quick bet sizes: the minimum, half the pot, the pot, and all-in. A pot-sized raise calls first
 * and then raises by the pot after the call. Sizes that come out the same are shown once.
 */
export function betPresets(state: TableStateResponse): BetPreset[] {
  const legal = state.legalActions;
  if (!legal.yourTurn || !legal.canRaise) return [];
  const afterCall = state.potTotal + legal.callAmount;
  const presets: BetPreset[] = [
    { label: 'Min', amount: legal.minRaiseTo },
    { label: '½ pot', amount: clamp(state.currentBet + afterCall / 2, legal) },
    { label: 'Pot', amount: clamp(state.currentBet + afterCall, legal) },
    { label: 'All-in', amount: legal.maxRaiseTo },
  ];
  return presets.filter((p, i) => presets.findIndex((q) => q.amount === p.amount) === i);
}

/** "Bet", "Raise to" or "All-in", for the confirm button. */
export function betVerb(state: TableStateResponse, amount: number): string {
  if (amount >= state.legalActions.maxRaiseTo) return 'All-in';
  return state.currentBet === 0 ? 'Bet' : 'Raise to';
}
