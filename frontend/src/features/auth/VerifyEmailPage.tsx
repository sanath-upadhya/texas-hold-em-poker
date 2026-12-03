import { useMutation } from '@tanstack/react-query';
import { useState } from 'react';
import { Link, Navigate, useNavigate } from 'react-router';
import { useServices } from '../../app/services';
import { ApiError } from '../../core/api/errors';
import {
  clearPendingRegistration,
  fromResponse,
  loadPendingRegistration,
  savePendingRegistration,
  type PendingRegistration,
} from '../../core/auth/pendingRegistration';
import { Alert } from '../../ui/Alert';
import { Button } from '../../ui/Button';
import { CodeInput } from '../../ui/CodeInput';
import { formatCountdown, useNow } from '../../ui/useNow';
import { AuthLayout } from './AuthLayout';

const CODE_LENGTH = 6;

type Message = { tone: 'error' | 'success'; text: string } | null;

/** Step 2 of registration: enter the 6-digit code that was emailed. */
export function VerifyEmailPage() {
  const [pending, setPending] = useState<PendingRegistration | null>(loadPendingRegistration);
  if (!pending) return <Navigate to="/register" replace />;
  return <VerifyForm pending={pending} onPendingChange={setPending} />;
}

function VerifyForm({
  pending,
  onPendingChange,
}: {
  pending: PendingRegistration;
  onPendingChange: (p: PendingRegistration) => void;
}) {
  const { api, auth } = useServices();
  const navigate = useNavigate();
  const now = useNow();

  const [code, setCode] = useState('');
  const [message, setMessage] = useState<Message>(null);
  const [invalid, setInvalid] = useState(false);
  // The registration can't be completed any more (too many wrong codes, or it's gone).
  const [dead, setDead] = useState(false);
  const [serverSaysExpired, setServerSaysExpired] = useState(false);

  const expired = serverSaysExpired || now >= pending.expiresAt;
  const resendWait = pending.resendAt - now;

  const verify = useMutation({
    mutationFn: api.verifyRegistration,
    onSuccess: (result) => {
      clearPendingRegistration();
      auth.getState().signIn(result);
      navigate('/lobby', { replace: true, state: { welcome: true } });
    },
    onError: (error) => {
      setCode('');
      if (!(error instanceof ApiError)) {
        setMessage({ tone: 'error', text: error.message });
        return;
      }
      const remaining = error.numberField('attemptsRemaining');
      if (error.status === 400 && remaining !== undefined && remaining > 0) {
        setInvalid(true);
        setMessage({
          tone: 'error',
          text: `Incorrect code. ${remaining} ${remaining === 1 ? 'attempt' : 'attempts'} left.`,
        });
      } else if (error.status === 410) {
        setServerSaysExpired(true);
        setMessage(null);
      } else if (error.status === 404 || error.status === 409 || remaining === 0) {
        clearPendingRegistration();
        setDead(true);
        setMessage({ tone: 'error', text: error.message });
      } else {
        setMessage({ tone: 'error', text: error.message });
      }
    },
  });

  const resend = useMutation({
    mutationFn: () => api.resendCode(pending.registrationId),
    onSuccess: (response) => {
      const next = fromResponse(response);
      savePendingRegistration(next);
      onPendingChange(next);
      setCode('');
      setInvalid(false);
      setServerSaysExpired(false);
      setMessage({
        tone: 'success',
        text: 'We sent a new code. The previous code no longer works.',
      });
    },
    onError: (error) => {
      if (error instanceof ApiError && error.status === 429) {
        const wait = error.numberField('retryAfterSeconds') ?? 60;
        const next = { ...pending, resendAt: Date.now() + wait * 1000 };
        savePendingRegistration(next);
        onPendingChange(next);
      }
      if (error instanceof ApiError && error.status === 404) {
        clearPendingRegistration();
        setDead(true);
      }
      setMessage({ tone: 'error', text: error.message });
    },
  });

  function submit(value: string) {
    if (value.length === CODE_LENGTH && !verify.isPending && !expired) {
      verify.mutate({ registrationId: pending.registrationId, code: value });
    }
  }

  function onCodeChange(next: string) {
    setCode(next);
    if (invalid) setInvalid(false);
    // Submit automatically once all six digits are in (typed or pasted).
    if (next.length === CODE_LENGTH) submit(next);
  }

  return (
    <AuthLayout>
      <form
        noValidate
        className="flex flex-col gap-5"
        onSubmit={(e) => {
          e.preventDefault();
          submit(code);
        }}
      >
        <div className="flex flex-col gap-1.5">
          <h2 id="verify-heading" className="text-[26px] font-bold tracking-tight">
            Check your email
          </h2>
          <p className="text-[15px] text-muted">
            We sent a 6-digit code to{' '}
            <span className="font-semibold text-text">{pending.email}</span>. Enter it below to
            finish creating your account.
          </p>
        </div>

        {message && <Alert tone={message.tone}>{message.text}</Alert>}

        {dead ? (
          <Link
            to="/register"
            className="inline-flex h-12 items-center justify-center rounded-[10px] bg-accent font-bold text-on-accent hover:bg-accent-hover"
          >
            Register again
          </Link>
        ) : (
          <>
            <div className="flex flex-col gap-2">
              <span id="code-label" className="text-sm font-medium text-text-2">
                Verification code
              </span>
              <CodeInput
                value={code}
                onChange={onCodeChange}
                disabled={expired || verify.isPending}
                invalid={invalid}
                labelledBy="code-label"
                describedBy="code-expiry"
              />
              <span
                id="code-expiry"
                className={`text-[13px] ${expired ? 'text-danger-text' : 'text-muted'}`}
              >
                {expired
                  ? 'This code has expired. Send a new one to continue.'
                  : `Code expires in ${formatCountdown(pending.expiresAt - now)}`}
              </span>
            </div>

            <Button
              type="submit"
              loading={verify.isPending}
              disabled={expired || code.length < CODE_LENGTH}
              className="h-12 text-base"
            >
              Verify and create account
            </Button>

            <div className="flex flex-col items-center gap-1 text-sm text-muted">
              <span>Didn't get it? Check your spam folder, or</span>
              <button
                type="button"
                onClick={() => resend.mutate()}
                disabled={resendWait > 0 || resend.isPending}
                className="min-h-11 px-2 font-semibold text-accent hover:text-accent-hover disabled:cursor-not-allowed disabled:text-muted"
              >
                {resendWait > 0
                  ? `Resend code in ${formatCountdown(resendWait)}`
                  : resend.isPending
                    ? 'Sending…'
                    : 'Resend code'}
              </button>
            </div>
          </>
        )}

        <p className="text-center text-sm text-muted">
          Wrong email?{' '}
          <Link
            to="/register"
            onClick={clearPendingRegistration}
            className="font-semibold text-accent hover:text-accent-hover"
          >
            Go back
          </Link>
        </p>
      </form>
    </AuthLayout>
  );
}
