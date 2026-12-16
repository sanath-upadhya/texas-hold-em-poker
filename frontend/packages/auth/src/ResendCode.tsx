import { formatCountdown } from '@sanath-upadhya/ui';

/** "Didn't get it?" with the resend button, which counts down while it has to wait. */
export function ResendCode({
  wait,
  sending,
  onResend,
}: {
  /** Milliseconds until another code may be sent. */
  wait: number;
  sending: boolean;
  onResend: () => void;
}) {
  return (
    <div className="flex flex-col items-center gap-1 text-sm text-muted">
      <span>Didn't get it? Check your spam folder, or</span>
      <button
        type="button"
        onClick={onResend}
        disabled={wait > 0 || sending}
        className="min-h-11 px-2 font-semibold text-accent hover:text-accent-hover disabled:cursor-not-allowed disabled:text-muted"
      >
        {wait > 0
          ? `Resend code in ${formatCountdown(wait)}`
          : sending
            ? 'Sending…'
            : 'Resend code'}
      </button>
    </div>
  );
}
