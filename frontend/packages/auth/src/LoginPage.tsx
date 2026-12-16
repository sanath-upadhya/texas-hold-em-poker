import { useMutation } from '@tanstack/react-query';
import { useState, type FormEvent, type ReactNode } from 'react';
import { Link, useNavigate } from 'react-router';
import { Alert, Button, TextField } from '@sanath-upadhya/ui';
import { useAuthConfig } from './config.ts';
import { readProblem } from './core/problem.ts';
import { validateLogin } from './core/validation.ts';

/** Sign in with a username or email. Signing in always lands on `home`. */
export function LoginPage({
  notices,
}: {
  /** Your messages above the form (e.g. "Your account has been deleted"). */
  notices?: (state: { pending: boolean; failed: boolean }) => ReactNode;
}) {
  const { api, store, Layout, paths, words } = useAuthConfig();
  const navigate = useNavigate();

  const [login, setLogin] = useState('');
  const [password, setPassword] = useState('');
  const [errors, setErrors] = useState<{ login?: string; password?: string }>({});

  const mutation = useMutation({
    mutationFn: api.login,
    onSuccess: (result) => {
      store.getState().signIn(result);
      // Always home, never the page the user was on before signing out.
      navigate(paths.home, { replace: true });
    },
  });

  function onSubmit(event: FormEvent) {
    event.preventDefault();
    const found = validateLogin({ login, password });
    setErrors(found);
    if (Object.keys(found).length === 0) mutation.mutate({ login: login.trim(), password });
  }

  const formError =
    readProblem(mutation.error)?.status === 401
      ? 'Invalid username or password'
      : mutation.error?.message;

  return (
    <Layout>
      <form onSubmit={onSubmit} noValidate className="flex flex-col gap-5">
        <div className="flex flex-col gap-1.5">
          <h2 className="text-[28px] font-bold tracking-tight">Sign in</h2>
          <p className="text-[15px] text-muted">{words.loginIntro}</p>
        </div>
        {notices?.({ pending: mutation.isPending, failed: !!formError })}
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
          to={paths.forgotPassword}
          className="-mt-2 inline-flex min-h-11 items-center self-end text-sm font-semibold text-accent hover:text-accent-hover"
        >
          Forgot password?
        </Link>
        <Button type="submit" loading={mutation.isPending} className="h-12 text-base">
          Sign in
        </Button>
        <p className="text-center text-sm text-muted">
          New here?{' '}
          <Link to={paths.register} className="font-semibold text-accent hover:text-accent-hover">
            Create an account
          </Link>
        </p>
      </form>
    </Layout>
  );
}
