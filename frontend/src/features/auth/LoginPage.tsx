import { useMutation } from '@tanstack/react-query';
import { useState, type FormEvent } from 'react';
import { Link, useNavigate } from 'react-router';
import { useServices } from '../../app/services';
import { ApiError } from '../../core/api/errors';
import { takeSignOutNotice } from '../../core/auth/signOutNotice';
import { hasPendingInvite } from '../../core/privateTables/invite';
import { validateLogin } from '../../core/validation';
import { Alert } from '../../ui/Alert';
import { Button } from '../../ui/Button';
import { TextField } from '../../ui/TextField';
import { AuthLayout } from './AuthLayout';

export function LoginPage() {
  const { api, auth } = useServices();
  const navigate = useNavigate();
  // Set by the profile page after deleting the account; shown once.
  const [accountDeleted] = useState(() => takeSignOutNotice() === 'accountDeleted');
  // Opened an invite link while signed out; the lobby takes them on to it after signing in.
  const [invited] = useState(hasPendingInvite);

  const [login, setLogin] = useState('');
  const [password, setPassword] = useState('');
  const [errors, setErrors] = useState<{ login?: string; password?: string }>({});

  const mutation = useMutation({
    mutationFn: api.login,
    onSuccess: (result) => {
      auth.getState().signIn(result);
      // Always the lobby, never the page the user was on before signing out.
      navigate('/lobby', { replace: true });
    },
  });

  function onSubmit(event: FormEvent) {
    event.preventDefault();
    const found = validateLogin({ login, password });
    setErrors(found);
    if (Object.keys(found).length === 0) mutation.mutate({ login: login.trim(), password });
  }

  const formError =
    mutation.error instanceof ApiError && mutation.error.status === 401
      ? 'Invalid username or password'
      : mutation.error?.message;

  return (
    <AuthLayout>
      <form onSubmit={onSubmit} noValidate className="flex flex-col gap-5">
        <div className="flex flex-col gap-1.5">
          <h2 className="text-[28px] font-bold tracking-tight">Sign in</h2>
          <p className="text-[15px] text-muted">Welcome back. Use your username or email.</p>
        </div>
        {accountDeleted && !mutation.isPending && !formError && (
          <Alert tone="success">Your account has been deleted.</Alert>
        )}
        {invited && (
          <p
            role="status"
            className="rounded-lg border border-accent/50 bg-accent/10 px-3 py-2 text-[15px] text-text"
          >
            You're invited to a private table. Sign in, or create an account, to join it.
          </p>
        )}
        {formError && <Alert tone="error">{formError}</Alert>}
        <TextField
          label="Username or email"
          name="login"
          autoComplete="username"
          value={login}
          onChange={(e) => setLogin(e.target.value)}
          error={errors.login}
        />
        <TextField
          label="Password"
          name="password"
          type="password"
          autoComplete="current-password"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          error={errors.password}
        />
        <Link
          to="/forgot-password"
          className="-mt-2 inline-flex min-h-11 items-center self-end text-sm font-semibold text-accent hover:text-accent-hover"
        >
          Forgot password?
        </Link>
        <Button type="submit" loading={mutation.isPending} className="h-12 text-base">
          Sign in
        </Button>
        <p className="text-center text-sm text-muted">
          New here?{' '}
          <Link to="/register" className="font-semibold text-accent hover:text-accent-hover">
            Create an account
          </Link>
        </p>
      </form>
    </AuthLayout>
  );
}
