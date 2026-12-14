import { useState } from 'react';
import type { CoachHintResponse, CoachNoteResponse } from '../../core/api/types';
import { handLine, hintTitle, noteText, noteTitle, whyText } from '../../core/coach/coach';

/** The practice table header's Coach switch: hints on your turn and a note after each move. */
export function CoachSwitch({
  on,
  busy,
  onChange,
}: {
  on: boolean;
  busy: boolean;
  onChange: (on: boolean) => void;
}) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={on}
      disabled={busy}
      onClick={() => onChange(!on)}
      data-tour="coach-switch"
      title="Hints on your turn and a note after each move. Practice tables only."
      className={`flex h-11 shrink-0 items-center gap-2 rounded-[10px] border px-2.5 text-[13px] font-bold disabled:opacity-60 ${
        on ? 'border-accent/60 bg-accent/10 text-accent' : 'border-border bg-surface text-muted'
      }`}
    >
      <span
        className={`relative h-4 w-7 rounded-full ${on ? 'bg-accent' : 'bg-surface-2'}`}
        aria-hidden="true"
      >
        <span
          className={`absolute top-0.5 size-3 rounded-full bg-bg transition-all ${on ? 'left-3.5' : 'left-0.5'}`}
        />
      </span>
      Coach
    </button>
  );
}

function OddsBar({ win, need }: { win: number; need: number }) {
  return (
    <div className="relative h-2 rounded-full bg-surface-2" aria-hidden="true">
      <div
        className="absolute inset-y-0 left-0 rounded-full bg-success"
        style={{ width: `${win}%` }}
      />
      {need > 0 && (
        <div
          className="absolute -inset-y-1 w-0.5 bg-text"
          style={{ left: `calc(${need}% - 1px)` }}
        />
      )}
    </div>
  );
}

/** Advice for your turn: the suggested move, your chance of winning, what a call needs, and why. */
export function CoachHint({
  hint,
  last,
}: {
  hint: CoachHintResponse;
  /** The note on the move before this one, shown as one line (the bots may have answered fast). */
  last?: CoachNoteResponse | null;
}) {
  const [why, setWhy] = useState(false);
  return (
    <section
      aria-label="Coach hint"
      className="flex flex-col gap-1.5 rounded-xl border border-accent/40 bg-surface px-3 py-2"
    >
      {last && (
        <p className="flex items-center gap-2 border-b border-border pb-1.5 text-[12px] text-text-2">
          <span
            className={`grid size-4 shrink-0 place-items-center rounded-full text-[10px] font-bold ${TONE[last.verdict].badge}`}
            aria-hidden="true"
          >
            {TONE[last.verdict].mark}
          </span>
          <span>
            Last move: <span className="font-semibold text-text">{noteTitle(last)}</span>
          </span>
        </p>
      )}
      <div className="flex items-center gap-2">
        <p className="flex min-w-0 flex-1 flex-wrap items-baseline gap-x-2 text-[14px]">
          <span className="font-bold text-accent">{hintTitle(hint)}</span>
          <span className="text-[13px] text-muted">{handLine(hint)}</span>
        </p>
        <button
          type="button"
          aria-expanded={why}
          onClick={() => setWhy((w) => !w)}
          className="min-h-11 shrink-0 px-1 text-[13px] font-semibold text-accent hover:text-accent-hover"
        >
          {why ? 'Hide' : 'Why?'}
        </button>
      </div>
      <OddsBar win={hint.winPercent} need={hint.neededPercent} />
      <div className="flex justify-between text-[12px] text-text-2">
        <span>
          You win about <span className="font-bold text-success">{hint.winPercent}%</span>
        </span>
        {hint.neededPercent > 0 && (
          <span>
            Calling needs <span className="font-bold text-text">{hint.neededPercent}%</span>
          </span>
        )}
      </div>
      {why && (
        <p className="border-t border-border pt-2 text-[13px] text-text-2">{whyText(hint)}</p>
      )}
    </section>
  );
}

const TONE: Record<CoachNoteResponse['verdict'], { box: string; badge: string; mark: string }> = {
  GOOD: { box: 'border-success/40 bg-success/10', badge: 'bg-success text-bg', mark: '✓' },
  COULD_BE_BETTER: {
    box: 'border-accent/50 bg-accent/10',
    badge: 'bg-accent text-on-accent',
    mark: '!',
  },
  COSTLY: { box: 'border-danger/50 bg-danger/10', badge: 'bg-danger text-white', mark: '!' },
};

/** After your move: how it compared with the coach's suggestion. Stays until your next turn. */
export function CoachNote({ note }: { note: CoachNoteResponse }) {
  const tone = TONE[note.verdict];
  return (
    <section
      aria-label="Coach note on your last move"
      className={`flex items-start gap-3 rounded-xl border px-3 py-2 ${tone.box}`}
    >
      <span
        className={`grid size-7 shrink-0 place-items-center rounded-full text-[15px] font-bold ${tone.badge}`}
        aria-hidden="true"
      >
        {tone.mark}
      </span>
      <div className="flex flex-col gap-0.5">
        <p className="text-[14px] font-bold">{noteTitle(note)}</p>
        <p className="text-[13px] text-text-2">{noteText(note)}</p>
      </div>
    </section>
  );
}
