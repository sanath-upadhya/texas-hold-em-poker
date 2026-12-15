import { useRef, type ClipboardEvent, type KeyboardEvent } from 'react';

/**
 * A one-time-code input: one box per digit. Typing moves forward, Backspace moves back, and
 * pasting (or the phone's "from Messages/Mail" suggestion) fills every box at once.
 */
export function CodeInput({
  value,
  onChange,
  length = 6,
  disabled = false,
  invalid = false,
  labelledBy,
  describedBy,
}: {
  value: string;
  onChange: (value: string) => void;
  length?: number;
  disabled?: boolean;
  invalid?: boolean;
  labelledBy: string;
  describedBy?: string;
}) {
  const refs = useRef<(HTMLInputElement | null)[]>([]);
  const digits = Array.from({ length }, (_, i) => value[i] ?? '');

  const focus = (index: number) => refs.current[Math.max(0, Math.min(index, length - 1))]?.focus();

  function fillFrom(index: number, raw: string) {
    const incoming = raw.replace(/\D/g, '');
    if (!incoming) return;
    // Digits stay contiguous: typing in a box past the first empty one fills that empty one.
    const start = Math.min(index, value.length);
    const next = (value.slice(0, start) + incoming).slice(0, length);
    onChange(next);
    focus(next.length);
  }

  function onInput(index: number, raw: string) {
    if (raw === '') {
      onChange(value.slice(0, index));
      return;
    }
    // Typing into a box that already has a digit: keep only the new keystroke.
    const current = digits[index];
    const typed = current && raw.length > 1 && raw.startsWith(current) ? raw.slice(1) : raw;
    fillFrom(index, typed);
  }

  function onKeyDown(index: number, event: KeyboardEvent<HTMLInputElement>) {
    if (event.key === 'Backspace' && !digits[index] && index > 0) {
      event.preventDefault();
      onChange(value.slice(0, index - 1));
      focus(index - 1);
    } else if (event.key === 'ArrowLeft') {
      event.preventDefault();
      focus(index - 1);
    } else if (event.key === 'ArrowRight' && digits[index]) {
      event.preventDefault();
      focus(index + 1);
    }
  }

  function onPaste(index: number, event: ClipboardEvent<HTMLInputElement>) {
    event.preventDefault();
    fillFrom(index, event.clipboardData.getData('text'));
  }

  return (
    <div
      role="group"
      aria-labelledby={labelledBy}
      aria-describedby={describedBy}
      className="flex gap-2"
    >
      {digits.map((digit, i) => (
        <input
          key={i}
          ref={(el) => {
            refs.current[i] = el;
          }}
          value={digit}
          onChange={(e) => onInput(i, e.target.value)}
          onKeyDown={(e) => onKeyDown(i, e)}
          onPaste={(e) => onPaste(i, e)}
          disabled={disabled}
          inputMode="numeric"
          autoComplete={i === 0 ? 'one-time-code' : 'off'}
          aria-label={`Digit ${i + 1} of ${length}`}
          aria-invalid={invalid || undefined}
          className={`h-14 w-full min-w-0 rounded-[10px] border bg-surface text-center text-2xl font-bold text-text focus:outline-2 focus:outline-offset-1 focus:outline-accent disabled:opacity-50 ${
            invalid ? 'border-danger' : 'border-border'
          }`}
        />
      ))}
    </div>
  );
}
