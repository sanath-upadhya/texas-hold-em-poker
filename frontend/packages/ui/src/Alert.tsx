import type { ReactNode } from 'react';

const tones = {
  error: 'bg-[#3a1d1f] border-[#7a2e2c] text-[#ffb4b0]',
  success: 'bg-[#173a2a] border-[#2e7d57] text-[#bff0d6]',
};

export function Alert({
  tone,
  children,
  onDismiss,
}: {
  tone: keyof typeof tones;
  children: ReactNode;
  onDismiss?: () => void;
}) {
  return (
    <div
      role={tone === 'error' ? 'alert' : 'status'}
      className={`flex items-center gap-2.5 rounded-[10px] border px-3.5 py-3 text-sm ${tones[tone]}`}
    >
      <svg
        viewBox="0 0 24 24"
        className="size-[18px] shrink-0"
        fill="none"
        stroke="currentColor"
        strokeWidth="2"
        aria-hidden="true"
      >
        {tone === 'error' ? (
          <>
            <circle cx="12" cy="12" r="9" />
            <path d="M12 7v6M12 16.5v.5" />
          </>
        ) : (
          <path d="M5 12.5l4.5 4.5L19 7.5" />
        )}
      </svg>
      <span className="flex-1">{children}</span>
      {onDismiss && (
        <button
          type="button"
          onClick={onDismiss}
          aria-label="Dismiss"
          className="-m-2 grid size-9 place-items-center rounded-lg hover:bg-white/10"
        >
          <svg
            viewBox="0 0 24 24"
            className="size-4"
            fill="none"
            stroke="currentColor"
            strokeWidth="2"
            aria-hidden="true"
          >
            <path d="M6 6l12 12M18 6L6 18" />
          </svg>
        </button>
      )}
    </div>
  );
}
