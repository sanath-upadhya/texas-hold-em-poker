import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useId, useRef } from 'react';
import { Link } from 'react-router';
import { useAuth, useServices } from '../../app/services';
import { MINIMUM_AGE } from '../../core/legal/legal';
import { Alert } from '../../ui/Alert';
import { Button } from '../../ui/Button';

/**
 * Shown over every signed-in page while the account hasn't agreed to the current Terms and
 * Privacy policy: accounts from before they existed, or after a change players must accept again.
 * New accounts accept at sign-up, so they never see it.
 */
export function AcceptTermsGate() {
  const { api } = useServices();
  // Shared with the header (same query key), so it's fetched once.
  const me = useQuery({ queryKey: ['me'], queryFn: api.me });
  if (me.data?.termsAccepted !== false) return null;
  return <AcceptTermsDialog />;
}

const linkClass =
  'font-semibold text-accent underline-offset-4 hover:text-accent-hover hover:underline';

function AcceptTermsDialog() {
  const { api } = useServices();
  const queryClient = useQueryClient();
  const signOut = useAuth((s) => s.signOut);
  const titleId = useId();
  const textId = useId();
  const acceptRef = useRef<HTMLButtonElement>(null);

  const accept = useMutation({
    mutationFn: api.acceptTerms,
    onSuccess: (user) => queryClient.setQueryData(['me'], user),
  });

  useEffect(() => acceptRef.current?.focus(), []);

  const error = accept.isError ? "Couldn't save that. Please try again." : undefined;

  return (
    <div className="fixed inset-0 z-[60] flex items-end justify-center bg-black/70 p-4 sm:items-center">
      <div
        role="alertdialog"
        aria-modal="true"
        aria-labelledby={titleId}
        aria-describedby={textId}
        className="flex w-full max-w-md flex-col gap-4 rounded-2xl border border-border bg-surface p-5 shadow-[0_20px_40px_rgba(0,0,0,.5)]"
      >
        <h2 id={titleId} className="text-lg font-semibold">
          Please accept our Terms
        </h2>
        <div id={textId} className="flex flex-col gap-2 text-sm leading-relaxed text-text-2">
          <p>
            We've published our{' '}
            <Link to="/terms" target="_blank" className={linkClass}>
              Terms and Conditions
            </Link>{' '}
            and{' '}
            <Link to="/privacy" target="_blank" className={linkClass}>
              Privacy policy
            </Link>
            . To keep playing, please confirm you're {MINIMUM_AGE} or older and agree to them.
          </p>
        </div>
        {error && <Alert tone="error">{error}</Alert>}
        <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
          <Button variant="secondary" onClick={signOut}>
            Sign out
          </Button>
          <Button ref={acceptRef} loading={accept.isPending} onClick={() => accept.mutate()}>
            I'm {MINIMUM_AGE} or older and agree
          </Button>
        </div>
      </div>
    </div>
  );
}
