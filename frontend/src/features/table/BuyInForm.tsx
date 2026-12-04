import { useState } from 'react';
import { Button } from '../../ui/Button';
import { formatChips } from '../../ui/format';

/** Choose how many chips to bring to the table. */
export function BuyInForm({
  seat,
  minBuyIn,
  maxBuyIn,
  balance,
  busy,
  onConfirm,
  onCancel,
}: {
  seat: number;
  minBuyIn: number;
  maxBuyIn: number;
  balance: number;
  busy: boolean;
  onConfirm: (buyIn: number) => void;
  onCancel: () => void;
}) {
  const max = Math.min(maxBuyIn, balance);
  const [amount, setAmount] = useState(max);
  const canAfford = balance >= minBuyIn;
  const valid = canAfford && amount >= minBuyIn && amount <= max;

  return (
    <form
      aria-label="Buy in"
      className="flex flex-col gap-3 rounded-2xl border border-border bg-surface p-4"
      onSubmit={(e) => {
        e.preventDefault();
        if (valid) onConfirm(amount);
      }}
    >
      <div className="flex items-baseline justify-between gap-3">
        <h2 className="text-lg font-semibold">Sit in seat {seat + 1}</h2>
        <span className="text-[13px] text-muted">Balance {formatChips(balance)}</span>
      </div>
      {canAfford ? (
        <>
          <div className="flex items-center gap-3">
            <input
              type="range"
              aria-label="Buy-in slider"
              min={minBuyIn}
              max={max}
              value={amount}
              onChange={(e) => setAmount(Number(e.target.value))}
              className="h-11 flex-1 accent-accent"
            />
            <label className="sr-only" htmlFor="buy-in">
              Buy-in
            </label>
            <input
              id="buy-in"
              type="number"
              inputMode="numeric"
              min={minBuyIn}
              max={max}
              value={amount || ''}
              onChange={(e) => setAmount(Math.floor(Number(e.target.value)))}
              aria-invalid={!valid || undefined}
              className={`h-11 w-28 rounded-[10px] border bg-bg px-3 text-right text-base ${
                valid ? 'border-border' : 'border-danger'
              }`}
            />
          </div>
          <p className={`text-[13px] ${valid ? 'text-muted' : 'text-danger-text'}`}>
            Between {formatChips(minBuyIn)} and {formatChips(max)}
          </p>
        </>
      ) : (
        <p className="text-sm text-danger-text">
          You need at least {formatChips(minBuyIn)} chips to sit here.
        </p>
      )}
      <div className="grid grid-cols-2 gap-2">
        <Button type="button" variant="ghost" onClick={onCancel}>
          Cancel
        </Button>
        <Button type="submit" loading={busy} disabled={!valid}>
          Buy in {valid ? formatChips(amount) : ''}
        </Button>
      </div>
    </form>
  );
}
