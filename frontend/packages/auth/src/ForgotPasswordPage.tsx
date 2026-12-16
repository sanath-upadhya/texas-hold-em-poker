import { useMutation } from '@tanstack/react-query';
import { useState, type FormEvent } from 'react';
import { Link, useNavigate } from 'react-router';
import { Alert, Button, TextField } from '@sanath-upadhya/ui';
import { useAuthConfig } from './config.ts';
import { pendingFrom } from './core/pendingCode.ts';
import { readProblem } from './core/problem.ts';
import { validateEmail } from './core/validation.ts';

/** Forgot password, step 1: the account's email address, to send a reset code to. */
export function ForgotPasswordPage() {
  const { api, Layout, paths, pendingReset } = useAuthConfig();
  const navigate = useNavigate();
  const [email, setEmail] = useState('');
  const [error, setError] = useState<string>();

  const mutation = useMutation({
    mutationFn: api.forgotPassword,
    onSuccess: (sent) => {
      pendingReset.save(pendingFrom(sent));
      navigate(paths.resetPassword);
    },
    onError: (err) => {
      const problem = readProblem(err);
      if (problem?.status === 400 && problem.fieldErrors.email) {
        setError(problem.fieldErrors.email);
      }
    },
  });

  function onSubmit(event: FormEvent) {
    event.preventDefault();
    const found = validateEmail(email);
    setError(found);
    if (!found) mutation.mutate(email.trim());
  }

  const handled = readProblem(mutation.error)?.status === 400;
  const formError = mutation.error && !handled ? mutation.error.message : undefined;

  return (
    <Layout>
      <form onSubmit={onSubmit} noValidate className="flex flex-col gap-5">
        <div className="flex flex-col gap-1.5">
          <h2 className="text-[26px] font-bold tracking-tight">Forgot your password?</h2>
          <p className="text-[15px] text-muted">
            Enter the email address of your account and we'll send you a code to set a new password.
          </p>
        </div>
        {formError && <Alert tone="error">{formError}</Alert>}
        <TextField
          label="Email"
          name="email"
          type="email"
          autoComplete="email"
          value={email}
          onChange={(e) => {
            setEmail(e.target.value);
            setError(undefined);
          }}
          error={error}
        />
        <Button type="submit" loading={mutation.isPending} className="h-12 text-base">
          Send code
        </Button>
        <p className="text-center text-sm text-muted">
          Remembered it?{' '}
          <Link to={paths.login} className="font-semibold text-accent hover:text-accent-hover">
            Sign in
          </Link>
        </p>
      </form>
    </Layout>
  );
}
