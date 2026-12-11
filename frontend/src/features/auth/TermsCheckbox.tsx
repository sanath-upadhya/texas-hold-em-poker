import { useId } from 'react';
import { Link } from 'react-router';
import { MINIMUM_AGE } from '../../core/legal/legal';

const linkClass =
  'font-semibold text-accent underline-offset-4 hover:text-accent-hover hover:underline';

/**
 * The sign-up form's consent box. The links open in a new tab so the half-filled form stays put.
 */
export function TermsCheckbox({
  checked,
  onChange,
  error,
}: {
  checked: boolean;
  onChange: (checked: boolean) => void;
  error?: string;
}) {
  const id = useId();
  const errorId = `${id}-error`;
  return (
    <div className="flex flex-col gap-1.5">
      <div className="flex items-start gap-3">
        {/* The 44px touch target wraps a normal-size box. */}
        <span className="-m-2.5 grid size-11 shrink-0 place-items-center">
          <input
            id={id}
            type="checkbox"
            name="acceptTerms"
            checked={checked}
            onChange={(e) => onChange(e.target.checked)}
            aria-invalid={error ? true : undefined}
            aria-describedby={error ? errorId : undefined}
            className="size-5 cursor-pointer accent-accent"
          />
        </span>
        <label htmlFor={id} className="cursor-pointer text-sm leading-relaxed text-text-2">
          I'm {MINIMUM_AGE} or older and agree to the{' '}
          <Link to="/terms" target="_blank" className={linkClass}>
            Terms and Conditions
          </Link>{' '}
          and{' '}
          <Link to="/privacy" target="_blank" className={linkClass}>
            Privacy policy
          </Link>
          .
        </label>
      </div>
      {error && (
        <span id={errorId} className="text-[13px] text-danger-text">
          {error}
        </span>
      )}
    </div>
  );
}
