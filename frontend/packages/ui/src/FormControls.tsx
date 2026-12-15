import type { ReactNode } from 'react';

/** A setting with an uppercase label above it and an optional hint below. */
export function Field({
  label,
  hint,
  tour,
  children,
}: {
  label: string;
  hint?: string;
  /** Its `data-tour` name, for a guided tour to point at. */
  tour?: string;
  children: ReactNode;
}) {
  return (
    <div className="flex flex-col gap-2" data-tour={tour}>
      <span className="text-[13px] font-semibold uppercase tracking-[.08em] text-muted">
        {label}
      </span>
      {children}
      {hint && <span className="text-[12px] text-muted">{hint}</span>}
    </div>
  );
}

/** A row of buttons, one pressed: picks one of a few options. */
export function Segmented<T extends string>({
  label,
  options,
  value,
  onChange,
}: {
  label: string;
  options: { id: T; name: string; disabled?: boolean; note?: string }[];
  value: T | null;
  onChange: (id: T) => void;
}) {
  return (
    <div
      role="group"
      aria-label={label}
      className="flex w-full rounded-[12px] border border-border bg-surface p-1 sm:w-fit"
    >
      {options.map((o) => (
        <button
          key={o.id}
          type="button"
          aria-pressed={o.id === value}
          disabled={o.disabled}
          onClick={() => onChange(o.id)}
          className={`flex min-h-11 flex-1 flex-col items-center justify-center rounded-[9px] px-4 text-[15px] font-semibold disabled:cursor-not-allowed disabled:opacity-45 sm:min-w-24 ${
            o.id === value
              ? 'bg-accent text-on-accent'
              : 'text-text-2 enabled:hover:bg-surface-2 enabled:hover:text-text'
          }`}
        >
          {o.name}
          {o.note && (
            <span className="text-[10px] font-semibold uppercase leading-3 tracking-wider">
              {o.note}
            </span>
          )}
        </button>
      ))}
    </div>
  );
}

/** A square − or + button for a number picker. */
export function StepButton({
  label,
  disabled,
  onClick,
  children,
}: {
  label: string;
  disabled: boolean;
  onClick: () => void;
  children: ReactNode;
}) {
  return (
    <button
      type="button"
      aria-label={label}
      disabled={disabled}
      onClick={onClick}
      className="grid size-11 place-items-center rounded-[10px] border border-border bg-surface text-xl font-bold hover:bg-surface-2 disabled:opacity-40"
    >
      {children}
    </button>
  );
}
