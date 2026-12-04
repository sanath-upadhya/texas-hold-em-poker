import { useMutation } from '@tanstack/react-query';
import { useState, type FormEvent } from 'react';
import { Link, Navigate, useNavigate } from 'react-router';
import { useServices } from '../../app/services';
import { ApiError } from '../../core/api/errors';
import {
  clearPendingPasswordReset,
  fromResetResponse,
  loadPendingPasswordReset,
  savePendingPasswordReset,
  type PendingPasswordReset,
} from '../../core/auth/pendingPasswordReset';
import {
  validateNewPassword,
  type FieldErrors,
  type NewPasswordInput,
} from '../../core/validation';
import { Alert } from '../../ui/Alert';
import { Button } from '../../ui/Button';
import { CodeInput } from '../../ui/CodeInput';
import { TextField } from '../../ui/TextField';
import { formatCountdown, useNow } from '../../ui/useNow';
import { AuthLayout } from './AuthLayout';

const CODE_LENGTH = 6;

type Message = { tone: 'error' | 'success'; text: string } | null;

/** Forgot password, step 2: the emailed code and a new password. */
export function ResetPasswordPage() {
  const [pending, setPending] = useState<PendingPasswordReset | null>(loadPendingPasswordReset);
  if (!pending) return <Navigate to="/forgot-password" replace />;
  return <ResetForm pending={pending} onPendingChange={setPending} />;
}

function ResetForm({
  pending,
  onPendingChange,
}: {
  pending: PendingPasswordReset;
  onPendingChange: (p: PendingPasswordReset) => void;
}) {
  const { api, auth } = useServices();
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
  // The request can't be completed any more (too many wrong codes, or it's gone).
  const [dead, setDead] = useState(false);
  const [serverSaysExpired, setServerSaysExpired] = useState(false);

  const expired = serverSaysExpired || now >= pending.expiresAt;
  const resendWait = pending.resendAt - now;

  const reset = useMutation({
    mutationFn: api.resetPassword,
    onSuccess: (result) => {
      clearPendingPasswordReset();
      auth.getState().signIn(result);
      navigate('/lobby', { replace: true });
    },
    onError: (error) => {
      if (!(error instanceof ApiError)) {
        setMessage({ tone: 'error', text: error.message });
        return;
      }
      const remaining = error.numberField('attemptsRemaining');
      if (error.status === 400 && remaining !== undefined && remaining > 0) {
        setCode('');
        setInvalid(true);
        setMessage({
          tone: 'error',
          text: `Incorrect code. ${remaining} ${remaining === 1 ? 'attempt' : 'attempts'} left.`,
        });
      } else if (error.status === 400 && remaining === undefined) {
        setErrors(error.fieldErrors);
        setMessage(null);
      } else if (error.status === 410) {
        setServerSaysExpired(true);
        setMessage(null);
      } else if (error.status === 404 || remaining === 0) {
        clearPendingPasswordReset();
        setDead(true);
        setMessage({ tone: 'error', text: error.message });
      } else {
        setMessage({ tone: 'error', text: error.message });
      }
    },
  });

  const resend = useMutation({
    mutationFn: () => api.resendResetCode(pending.resetId),
    onSuccess: (response) => {
      const next = fromResetResponse(response);
      savePendingPasswordReset(next);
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
        savePendingPasswordReset(next);
        onPendingChange(next);
      }
      if (error instanceof ApiError && error.status === 404) {
        clearPendingPasswordReset();
        setDead(true);
      }
      setMessage({ tone: 'error', text: error.message });
    },
  });

  const update = (field: keyof NewPasswordInput) => (e: React.ChangeEvent<HTMLInputElement>) => {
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
      reset.mutate({ resetId: pending.resetId, code, newPassword: passwords.newPassword });
    }
  }

  return (
    <AuthLayout>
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
          <Link
            to="/forgot-password"
            className="inline-flex h-12 items-center justify-center rounded-[10px] bg-accent font-bold text-on-accent hover:bg-accent-hover"
          >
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
            to="/forgot-password"
            onClick={clearPendingPasswordReset}
            className="font-semibold text-accent hover:text-accent-hover"
          >
            Go back
          </Link>
        </p>
      </form>
    </AuthLayout>
  );
}
