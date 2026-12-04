import { useEffect } from 'react';
import { useServices } from '../../app/services';
import type { TopUpStatusResponse } from '../../core/api/types';
import { Alert } from '../../ui/Alert';
import { Button } from '../../ui/Button';
import { ChipIcon } from '../../ui/ChipIcon';
import { formatChips } from '../../ui/format';
import { useNow } from '../../ui/useNow';
import { formatTimeLeft, formatWhen } from './format';
import type { TopUp } from './useTopUp';

/**
 * Lobby: a "Get free chips" card when you're low on chips, or how long until the next free top-up
 * while the daily cooldown runs. Nothing otherwise.
 */
export function TopUpCard({ status, claim }: TopUp) {
  if (!status) return null;
  if (status.available) {
    return (
      <section
        aria-label="Free chips"
        className="flex flex-col gap-3 rounded-2xl border border-accent/50 bg-accent/10 p-4 md:flex-row md:items-center"
      >
        <div className="flex min-w-0 flex-1 items-start gap-3">
          <ChipIcon className="mt-0.5 size-6 shrink-0 text-accent" />
          <div className="flex flex-col gap-0.5">
            <p className="font-semibold">Running low on chips?</p>
            <p className="text-[13px] text-muted">
              Get {formatChips(status.amount)} free chips to bring you back up to{' '}
              {formatChips(status.topUpTo)}. You can top up once a day.
            </p>
          </div>
        </div>
        <Button loading={claim.isPending} onClick={() => claim.mutate()}>
          Get {formatChips(status.amount)} free chips
        </Button>
        {claim.isError && <Alert tone="error">{claim.error.message}</Alert>}
      </section>
    );
  }
  if (status.nextTopUpAt) {
    return (
      <div className="flex items-center gap-3 rounded-2xl border border-border bg-surface p-4">
        <ChipIcon className="size-5 shrink-0 text-muted" />
        <p className="text-[14px] text-text-2" role="status">
          <NextTopUp status={status} />
        </p>
      </div>
    );
  }
  return null;
}

/** "Next free top-up tomorrow at 7:25 AM (in 23 h 59 min)." Refreshes the status when it's due. */
function NextTopUp({ status }: { status: TopUpStatusResponse }) {
  const { queryClient } = useServices();
  const now = useNow(30_000);
  const at = status.nextTopUpAt ? Date.parse(status.nextTopUpAt) : 0;
  const due = at > 0 && now >= at;
  useEffect(() => {
    if (due) void queryClient.invalidateQueries({ queryKey: ['top-up'] });
  }, [due, queryClient]);
  if (!status.nextTopUpAt || due) return null;
  return (
    <>
      Next free top-up{' '}
      <span className="font-semibold text-text">{formatWhen(status.nextTopUpAt, now)}</span> (in{' '}
      {formatTimeLeft(at - now)}).
    </>
  );
}

/**
 * Table: you're seated with no chips left after a hand. Rebuy from the balance if it covers the
 * minimum buy-in, else top up first if a top-up is available, else say when the next one is.
 */
export function BustedPanel({
  status,
  canRebuy,
  busy,
  onRebuy,
  onLeave,
  leaving,
}: {
  status: TopUpStatusResponse | undefined;
  /** The balance covers the minimum buy-in without a top-up. */
  canRebuy: boolean;
  busy: boolean;
  onRebuy: (topUpFirst: boolean) => void;
  onLeave: () => void;
  leaving: boolean;
}) {
  const topUpFirst = !canRebuy && !!status?.available;
  return (
    <section
      aria-label="Out of chips"
      className="flex flex-col gap-3 rounded-2xl border border-border bg-surface p-4 text-center"
    >
      <h2 className="text-lg font-semibold">You're out of chips</h2>
      {canRebuy ? (
        <p className="text-[14px] text-muted">Buy back in from your balance to keep your seat.</p>
      ) : topUpFirst ? (
        <p className="text-[14px] text-muted">
          Top up with {formatChips(status.amount)} free chips and buy back in to keep your seat.
        </p>
      ) : status?.nextTopUpAt ? (
        <p className="text-[14px] text-muted">
          <NextTopUp status={status} /> Until then you can leave the seat and watch.
        </p>
      ) : (
        <p className="text-[14px] text-muted">You don't have enough chips to buy back in here.</p>
      )}
      <div className="grid grid-cols-2 gap-2">
        <Button variant="ghost" loading={leaving} onClick={onLeave}>
          Leave seat
        </Button>
        <Button
          loading={busy}
          disabled={!canRebuy && !topUpFirst}
          onClick={() => onRebuy(topUpFirst)}
        >
          {topUpFirst ? 'Top up & rebuy' : 'Rebuy'}
        </Button>
      </div>
    </section>
  );
}
