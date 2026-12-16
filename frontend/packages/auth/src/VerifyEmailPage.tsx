import { useMutation } from '@tanstack/react-query';
import { useState } from 'react';
import { Link, Navigate, useNavigate } from 'react-router';
import { Alert, Button, CodeInput, formatCountdown, useNow } from '@sanath-upadhya/ui';
import { useAuthConfig } from './config.ts';
import { pendingFrom, type PendingCode } from './core/pendingCode.ts';
import { errorMessage, readProblem } from './core/problem.ts';
import {
  CODE_LENGTH,
  incorrectCode,
  NEW_CODE_SENT,
  START_AGAIN_CLASS,
  type Message,
} from './codeStep.ts';
import { ResendCode } from './ResendCode.tsx';

/**
 * Sign-up step 2: the 6-digit code that was emailed. Once it's right the account exists and is
 * signed in, and the page goes `home` with `{ welcome: true }` as navigation state.
 */
export function VerifyEmailPage() {
  const { paths, pendingRegistration } = useAuthConfig();
  const [pending, setPending] = useState<PendingCode | null>(pendingRegistration.load);
  if (!pending) return <Navigate to={paths.register} replace />;
  return <VerifyForm pending={pending} onPendingChange={setPending} />;
}

function VerifyForm({
  pending,
  onPendingChange,
}: {
  pending: PendingCode;
  onPendingChange: (p: PendingCode) => void;
}) {
  const { api, store, Layout, paths, pendingRegistration } = useAuthConfig();
  const navigate = useNavigate();
  const now = useNow();

  const [code, setCode] = useState('');
  const [message, setMessage] = useState<Message>(null);
  const [invalid, setInvalid] = useState(false);
  // The sign-up can't be finished any more (too many wrong codes, or it's gone).
  const [dead, setDead] = useState(false);
  const [serverSaysExpired, setServerSaysExpired] = useState(false);

  const expired = serverSaysExpired || now >= pending.expiresAt;

  const verify = useMutation({
    mutationFn: api.verifyRegistration,
    onSuccess: (result) => {
      pendingRegistration.clear();
      store.getState().signIn(result);
      navigate(paths.home, { replace: true, state: { welcome: true } });
    },
    onError: (error) => {
      setCode('');
      const problem = readProblem(error);
      if (!problem) {
        setMessage({ tone: 'error', text: errorMessage(error) });
        return;
      }
      const remaining = problem.number('attemptsRemaining');
      if (problem.status === 400 && remaining !== undefined && remaining > 0) {
        setInvalid(true);
        setMessage({ tone: 'error', text: incorrectCode(remaining) });
      } else if (problem.status === 410) {
        setServerSaysExpired(true);
        setMessage(null);
      } else if (problem.status === 404 || problem.status === 409 || remaining === 0) {
        pendingRegistration.clear();
        setDead(true);
        setMessage({ tone: 'error', text: problem.message });
      } else {
        setMessage({ tone: 'error', text: problem.message });
      }
    },
  });

  const resend = useMutation({
    mutationFn: () => api.resendRegistrationCode(pending.id),
    onSuccess: (sent) => {
      const next = pendingFrom(sent);
      pendingRegistration.save(next);
      onPendingChange(next);
      setCode('');
      setInvalid(false);
      setServerSaysExpired(false);
      setMessage(NEW_CODE_SENT);
    },
    onError: (error) => {
      const problem = readProblem(error);
      if (problem?.status === 429) {
        const wait = problem.number('retryAfterSeconds') ?? 60;
        const next = { ...pending, resendAt: Date.now() + wait * 1000 };
        pendingRegistration.save(next);
        onPendingChange(next);
      }
      if (problem?.status === 404) {
        pendingRegistration.clear();
        setDead(true);
      }
      setMessage({ tone: 'error', text: errorMessage(error) });
    },
  });

  function submit(value: string) {
    if (value.length === CODE_LENGTH && !verify.isPending && !expired) {
      verify.mutate({ id: pending.id, code: value });
    }
  }

  function onCodeChange(next: string) {
    setCode(next);
    if (invalid) setInvalid(false);
    // Submit automatically once all six digits are in (typed or pasted).
    if (next.length === CODE_LENGTH) submit(next);
  }

  return (
    <Layout>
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
          <Link to={paths.register} className={START_AGAIN_CLASS}>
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

            <ResendCode
              wait={pending.resendAt - now}
              sending={resend.isPending}
              onResend={() => resend.mutate()}
            />
          </>
        )}

        <p className="text-center text-sm text-muted">
          Wrong email?{' '}
          <Link
            to={paths.register}
            onClick={pendingRegistration.clear}
            className="font-semibold text-accent hover:text-accent-hover"
          >
            Go back
          </Link>
        </p>
      </form>
    </Layout>
  );
}
