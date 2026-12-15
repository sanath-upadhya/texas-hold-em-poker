import { useEffect, useId, useRef } from 'react';
import { Button } from '@sanath-upadhya/ui';

/**
 * Asked when a seated player presses the browser's Back (or Forward) button. Between hands they
 * can stand up now; during a hand they're dealt into, the server only lets them leave once it
 * ends, so the choice is to leave after it.
 */
export function LeaveTableDialog({
  dealtIn,
  busy,
  onStay,
  onLeave,
}: {
  dealtIn: boolean;
  busy: boolean;
  onStay: () => void;
  onLeave: () => void;
}) {
  const titleId = useId();
  const textId = useId();
  const stayRef = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    stayRef.current?.focus();
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onStay();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onStay]);

  return (
    <div className="fixed inset-0 z-50 flex items-end justify-center bg-black/60 p-4 sm:items-center">
      <div
        role="alertdialog"
        aria-modal="true"
        aria-labelledby={titleId}
        aria-describedby={textId}
        className="flex w-full max-w-sm flex-col gap-4 rounded-2xl border border-border bg-surface p-5 shadow-[0_20px_40px_rgba(0,0,0,.5)]"
      >
        <h2 id={titleId} className="text-lg font-semibold">
          Leave the table?
        </h2>
        <p id={textId} className="text-sm text-text-2">
          {dealtIn
            ? "You're in this hand. You can leave as soon as it ends, and your chips go back to your balance."
            : "You'll give up your seat, and your chips go back to your balance."}
        </p>
        <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
          <Button ref={stayRef} variant="secondary" onClick={onStay}>
            Stay
          </Button>
          <Button loading={busy} onClick={onLeave}>
            {dealtIn ? 'Leave after this hand' : 'Leave'}
          </Button>
        </div>
      </div>
    </div>
  );
}
