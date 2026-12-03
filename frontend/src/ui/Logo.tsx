export function SpadeIcon({ className = 'size-6' }: { className?: string }) {
  return (
    <svg viewBox="0 0 24 24" className={className} aria-hidden="true">
      <path
        d="M12 2C9 6 4 8.5 4 13a4 4 0 0 0 7 2.6L10 20h4l-1-4.4A4 4 0 0 0 20 13c0-4.5-5-7-8-11z"
        fill="currentColor"
      />
    </svg>
  );
}

export function Logo({ className = '' }: { className?: string }) {
  return (
    <span className={`inline-flex items-center gap-2.5 font-bold ${className}`}>
      <SpadeIcon className="size-6 text-accent" />
      Hold'em
    </span>
  );
}
