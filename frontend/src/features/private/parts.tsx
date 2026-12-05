/** The little felt square the lobby uses for a table. */
export function FeltIcon({ className = 'size-11' }: { className?: string }) {
  return (
    <div
      className={`${className} shrink-0 rounded-xl border-2 border-felt-rail bg-[radial-gradient(circle_at_50%_40%,var(--color-felt-light),var(--color-felt-dark))]`}
      aria-hidden="true"
    />
  );
}

export function LockIcon({ className = 'size-3.5' }: { className?: string }) {
  return (
    <svg
      viewBox="0 0 24 24"
      className={className}
      fill="none"
      stroke="currentColor"
      strokeWidth="2.2"
      aria-hidden="true"
    >
      <rect x="5" y="11" width="14" height="10" rx="2" />
      <path d="M8 11V8a4 4 0 0 1 8 0v3" />
    </svg>
  );
}

/** "Private" with a lock; on small screens just the lock (the label stays for screen readers). */
export function PrivateBadge() {
  return (
    <span
      title="Private table"
      className="inline-flex shrink-0 items-center gap-1 rounded-full border border-border bg-surface-2 px-1.5 py-0.5 text-[11px] font-bold uppercase tracking-[.08em] text-text-2 sm:px-2"
    >
      <LockIcon className="size-3" />
      <span className="sr-only sm:not-sr-only">Private</span>
    </span>
  );
}
