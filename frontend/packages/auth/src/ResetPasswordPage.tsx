import { useMutation } from '@tanstack/react-query';
import { useState, type ChangeEvent, type FormEvent } from 'react';
import { Link, Navigate, useNavigate } from 'react-router';
import { Alert, Button, CodeInput, formatCountdown, TextField, useNow } from '@sanath-upadhya/ui';
import { useAuthConfig } from './config.ts';
import { pendingFrom, type PendingCode } from './core/pendingCode.ts';
import { errorMessage, readProblem } from './core/problem.ts';
import { validateNewPassword, type FieldErrors, type NewPasswordInput } from './core/validation.ts';
import {
  CODE_LENGTH,
  incorrectCode,
  NEW_CODE_SENT,
  START_AGAIN_CLASS,
  type Message,
} from './codeStep.ts';
import { ResendCode } from './ResendCode.tsx';

/** Forgot password, step 2: the emailed code and a new password; then signed in and `home`. */
export function ResetPasswordPage() {
  const { paths, pendingReset } = useAuthConfig();
  const [pending, setPending] = useState<PendingCode | null>(pendingReset.load);
  if (!pending) return <Navigate to={paths.forgotPassword} replace />;
  return <ResetForm pending={pending} onPendingChange={setPending} />;
}

function ResetForm({
  pending,
  onPendingChange,
}: {
  pending: PendingCode;
  onPendingChange: (p: PendingCode) => void;
}) {
  const { api, store, Layout, paths, pendingReset } = useAuthConfig();
  const navigate = useNavigate();
  const now = useNow();

  const [code, setCode] = useState('');
  const [passwords, setPasswords] = useState<NewPasswordInput>({
    newPassword: '',
    confirmPassword: '',
  });
  const [errors, setErrors] = useState<FieldErrors<NewPasswordInput & { code: string }>>({});
  const [message, setMessage] = useState<Message>(null);
  const [invalid, setInvalid] = useState(false);
  // The reset can't be finished any more (too many wrong codes, or it's gone).
  const [dead, setDead] = useState(false);
  const [serverSaysExpired, setServerSaysExpired] = useState(false);

  const expired = serverSaysExpired || now >= pending.expiresAt;

  const reset = useMutation({
    mutationFn: api.resetPassword,
    onSuccess: (result) => {
      pendingReset.clear();
      store.getState().signIn(result);
      navigate(paths.home, { replace: true });
    },
    onError: (error) => {
      const problem = readProblem(error);
      if (!problem) {
        setMessage({ tone: 'error', text: errorMessage(error) });
        return;
      }
      const remaining = problem.number('attemptsRemaining');
      if (problem.status === 400 && remaining !== undefined && remaining > 0) {
        setCode('');
        setInvalid(true);
        setMessage({ tone: 'error', text: incorrectCode(remaining) });
      } else if (problem.status === 400 && remaining === undefined) {
        setErrors(problem.fieldErrors);
        setMessage(null);
      } else if (problem.status === 410) {
        setServerSaysExpired(true);
        setMessage(null);
      } else if (problem.status === 404 || remaining === 0) {
        pendingReset.clear();
        setDead(true);
        setMessage({ tone: 'error', text: problem.message });
      } else {
        setMessage({ tone: 'error', text: problem.message });
      }
    },
  });

  const resend = useMutation({
    mutationFn: () => api.resendResetCode(pending.id),
    onSuccess: (sent) => {
      const next = pendingFrom(sent);
      pendingReset.save(next);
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
        pendingReset.save(next);
        onPendingChange(next);
      }
      if (problem?.status === 404) {
        pendingReset.clear();
        setDead(true);
      }
      setMessage({ tone: 'error', text: errorMessage(error) });
    },
  });

  const update = (field: keyof NewPasswordInput) => (e: ChangeEvent<HTMLInputElement>) => {
    setPasswords((p) => ({ ...p, [field]: e.target.value }));
    setErrors((errs) => ({ ...errs, [field]: undefined }));
  };

  function onSubmit(event: FormEvent) {
    event.preventDefault();
    if (expired || reset.isPending) return;
    const found: FieldErrors<NewPasswordInput & { code: string }> = validateNewPassword(passwords);
    if (code.length < CODE_LENGTH) found.code = 'Enter the 6-digit code from the email';
    setErrors(found);
    if (Object.keys(found).length === 0) {
      reset.mutate({ id: pending.id, code, newPassword: passwords.newPassword });
    }
  }

  return (
    <Layout>
      <form noValidate className="flex flex-col gap-5" onSubmit={onSubmit}>
        <div className="flex flex-col gap-1.5">
          <h2 className="text-[26px] font-bold tracking-tight">Set a new password</h2>
          <p className="text-[15px] text-muted">
            If an account uses <span className="font-semibold text-text">{pending.email}</span>, we
            sent it a 6-digit code. Enter it below with your new password.
          </p>
        </div>

        {message && <Alert tone={message.tone}>{message.text}</Alert>}

        {dead ? (
          <Link to={paths.forgotPassword} className={START_AGAIN_CLASS}>
            Start again
          </Link>
        ) : (
          <>
            <div className="flex flex-col gap-2">
              <span id="code-label" className="text-sm font-medium text-text-2">
                Reset code
              </span>
              <CodeInput
                value={code}
                onChange={(next) => {
                  setCode(next);
                  setInvalid(false);
                  setErrors((errs) => ({ ...errs, code: undefined }));
                }}
                disabled={expired || reset.isPending}
                invalid={invalid || !!errors.code}
                labelledBy="code-label"
                describedBy="code-expiry"
              />
              <span
                id="code-expiry"
                className={`text-[13px] ${expired || errors.code ? 'text-danger-text' : 'text-muted'}`}
              >
                {expired
                  ? 'This code has expired. Send a new one to continue.'
                  : (errors.code ?? `Code expires in ${formatCountdown(pending.expiresAt - now)}`)}
              </span>
            </div>

            <TextField
              label="New password"
              name="newPassword"
              type="password"
              autoComplete="new-password"
              value={passwords.newPassword}
              onChange={update('newPassword')}
              hint="At least 8 characters"
              error={errors.newPassword}
            />
            <TextField
              label="Confirm new password"
              name="confirmPassword"
              type="password"
              autoComplete="new-password"
              value={passwords.confirmPassword}
              onChange={update('confirmPassword')}
              error={errors.confirmPassword}
            />

            <Button
              type="submit"
              loading={reset.isPending}
              disabled={expired}
              className="h-12 text-base"
            >
              Reset password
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
            to={paths.forgotPassword}
            onClick={pendingReset.clear}
            className="font-semibold text-accent hover:text-accent-hover"
          >
            Go back
          </Link>
        </p>
      </form>
    </Layout>
  );
}
