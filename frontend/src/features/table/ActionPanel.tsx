import { useState } from 'react';
import type { ActionRequest, TableStateResponse } from '../../core/api/types';
import { betPresets, betVerb } from '../../core/table/betSizing';
import { Button } from '../../ui/Button';
import { formatChips } from '../../ui/format';

/**
 * Fold, check or call, and bet or raise with quick sizes or any amount. Shown on the viewer's
 * turn; `busy` while an action is on its way.
 */
export function ActionPanel({
  state,
  busy,
  onAct,
}: {
  state: TableStateResponse;
  busy: boolean;
  onAct: (action: ActionRequest) => void;
}) {
  const legal = state.legalActions;
  const presets = betPresets(state);
  const [raising, setRaising] = useState(false);
  const [amount, setAmount] = useState(() => presets[0]?.amount ?? 0);
  const valid = amount >= legal.minRaiseTo && amount <= legal.maxRaiseTo;
  const allInCall = !legal.canCheck && !legal.canRaise;

  return (
    <div className="relative flex flex-col gap-3">
      {raising && legal.canRaise && (
        <form
          aria-label="Bet size"
          className="flex flex-col gap-3 rounded-2xl border border-border bg-surface p-3 md:absolute md:grid md:grid-cols-[1fr_auto] md:items-center md:inset-x-0 md:bottom-full md:z-20 md:mb-2 md:shadow-[0_12px_32px_rgba(0,0,0,.55)]"
          onSubmit={(e) => {
            e.preventDefault();
            if (valid) onAct({ type: state.currentBet === 0 ? 'BET' : 'RAISE', amount });
          }}
        >
          <div className="grid grid-cols-4 gap-2 md:col-span-2">
            {presets.map((p) => (
              <button
                key={p.label}
                type="button"
                onClick={() => setAmount(p.amount)}
                aria-pressed={amount === p.amount}
                className={`flex min-h-12 flex-col items-center justify-center rounded-xl border-2 bg-bg text-text ${
                  amount === p.amount ? 'border-accent' : 'border-border'
                }`}
              >
                <span className="text-[11px] text-muted">{p.label}</span>
                <span className="text-sm font-bold">{formatChips(p.amount)}</span>
              </button>
            ))}
          </div>
          <div className="flex items-center gap-3">
            <input
              type="range"
              aria-label="Amount slider"
              min={legal.minRaiseTo}
              max={legal.maxRaiseTo}
              step={Math.max(1, Math.round(state.bigBlind / 2))}
              value={amount}
              onChange={(e) => setAmount(Number(e.target.value))}
              className="h-11 min-w-0 flex-1 accent-accent"
            />
            <label className="sr-only" htmlFor="bet-amount">
              Amount
            </label>
            <input
              id="bet-amount"
              type="number"
              inputMode="numeric"
              min={legal.minRaiseTo}
              max={legal.maxRaiseTo}
              value={amount || ''}
              onChange={(e) => setAmount(Math.floor(Number(e.target.value)))}
              aria-invalid={!valid || undefined}
              className={`h-11 w-28 rounded-[10px] border bg-bg px-3 text-right text-base ${
                valid ? 'border-border' : 'border-danger'
              }`}
            />
          </div>
          {!valid && (
            <p className="text-[13px] text-danger-text md:order-last md:col-span-2">
              Between {formatChips(legal.minRaiseTo)} and {formatChips(legal.maxRaiseTo)}
            </p>
          )}
          <Button
            type="submit"
            loading={busy}
            disabled={!valid}
            className="h-12 text-[17px] md:h-11 md:px-6"
          >
            {betVerb(state, amount)} {formatChips(amount)}
          </Button>
        </form>
      )}
      <div className="grid grid-cols-3 gap-2">
        <Button
          variant="danger"
          className="h-13"
          disabled={busy}
          onClick={() => onAct({ type: 'FOLD' })}
        >
          Fold
        </Button>
        {legal.canCheck ? (
          <Button
            variant="secondary"
            className="h-13"
            disabled={busy}
            onClick={() => onAct({ type: 'CHECK' })}
          >
            Check
          </Button>
        ) : (
          <Button
            variant="secondary"
            className="h-13"
            disabled={busy}
            onClick={() => onAct({ type: 'CALL' })}
          >
            {allInCall ? 'All-in' : 'Call'} {formatChips(legal.callAmount)}
          </Button>
        )}
        <Button
          className="h-13"
          disabled={busy || !legal.canRaise}
          aria-expanded={raising}
          onClick={() => setRaising((r) => !r)}
        >
          {state.currentBet === 0 ? 'Bet' : 'Raise'}
        </Button>
      </div>
    </div>
  );
}
