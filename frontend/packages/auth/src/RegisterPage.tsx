import { useMutation } from '@tanstack/react-query';
import { useState, type ChangeEvent, type FormEvent, type ReactNode } from 'react';
import { Link, useNavigate } from 'react-router';
import { Alert, Button, TextField } from '@sanath-upadhya/ui';
import { useAuthConfig } from './config.ts';
import { pendingFrom } from './core/pendingCode.ts';
import { readProblem } from './core/problem.ts';
import { validateSignUp, type SignUpFields } from './core/validation.ts';

/** What your own sign-up fields get: the errors on them (from you or the server) and a way to clear one. */
export interface ExtraFieldsContext {
  errors: Record<string, string | undefined>;
  clearError: (field: string) => void;
}

export interface RegisterPageProps {
  /** Above the form's messages and fields (e.g. who invited them). */
  top?: ReactNode;
  /** Your fields after the password (e.g. an invite code, a Terms checkbox). */
  extraFields?: (context: ExtraFieldsContext) => ReactNode;
  /** Your fields' values, sent with the username, email and password. */
  extraValues?: () => Record<string, unknown>;
  /** Your fields' errors before sending (field name → message). */
  validateExtra?: () => Record<string, string | undefined>;
  /** After the code was emailed, before going to the code page. */
  onRegistered?: () => void;
}

/** Sign-up step 1: username, email, password (and your fields); the code page follows. */
export function RegisterPage({
  top,
  extraFields,
  extraValues,
  validateExtra,
  onRegistered,
}: RegisterPageProps) {
  const { api, Layout, paths, words, pendingRegistration } = useAuthConfig();
  const navigate = useNavigate();

  const [form, setForm] = useState<SignUpFields>({ username: '', email: '', password: '' });
  const [errors, setErrors] = useState<Record<string, string | undefined>>({});

  const mutation = useMutation({
    mutationFn: api.register,
    onSuccess: (sent) => {
      // No account yet: it's made once the emailed code is entered.
      pendingRegistration.save(pendingFrom(sent));
      onRegistered?.();
      navigate(paths.verify);
    },
    onError: (error) => {
      const problem = readProblem(error);
      if (problem?.status === 400) setErrors(problem.fieldErrors);
      if (problem?.status === 409 && problem.field) {
        setErrors({ [problem.field]: problem.message });
      }
    },
  });

  const update = (field: keyof SignUpFields) => (e: ChangeEvent<HTMLInputElement>) => {
    setForm((f) => ({ ...f, [field]: e.target.value }));
    setErrors((errs) => ({ ...errs, [field]: undefined }));
  };
  const clearError = (field: string) => setErrors((errs) => ({ ...errs, [field]: undefined }));

  function onSubmit(event: FormEvent) {
    event.preventDefault();
    const found: Record<string, string | undefined> = {
      ...validateSignUp(form),
      ...validateExtra?.(),
    };
    const failed = Object.fromEntries(Object.entries(found).filter(([, v]) => v));
    setErrors(failed);
    if (Object.keys(failed).length === 0) {
      mutation.mutate({
        ...extraValues?.(),
        username: form.username.trim(),
        email: form.email.trim(),
        password: form.password,
      });
    }
  }

  // Field errors are shown on the fields; anything else (network, 5xx) goes in the banner.
  const status = readProblem(mutation.error)?.status;
  const handled = status === 400 || status === 409;
  const formError = mutation.error && !handled ? mutation.error.message : undefined;

  return (
    <Layout>
      <form onSubmit={onSubmit} noValidate className="flex flex-col gap-[18px]">
        <div className="flex flex-col gap-1.5">
          <h2 className="text-[26px] font-bold tracking-tight">Create your account</h2>
          <p className="text-[15px] text-muted">{words.registerIntro}</p>
        </div>
        {top}
        {formError && <Alert tone="error">{formError}</Alert>}
        <TextField
          label="Username"
          name="username"
          autoComplete="username"
          value={form.username}
          onChange={update('username')}
          hint="3–32 letters, numbers or _"
          error={errors.username}
        />
        <TextField
          label="Email"
          name="email"
          type="email"
          autoComplete="email"
          value={form.email}
          onChange={update('email')}
          error={errors.email}
        />
        <TextField
          label="Password"
          name="password"
          type="password"
          autoComplete="new-password"
          value={form.password}
          onChange={update('password')}
          hint="At least 8 characters"
          error={errors.password}
        />
        {extraFields?.({ errors, clearError })}
        <Button type="submit" loading={mutation.isPending} className="h-12 text-base">
          Create account
        </Button>
        <p className="text-center text-sm text-muted">
          Already have an account?{' '}
          <Link to={paths.login} className="font-semibold text-accent hover:text-accent-hover">
            Sign in
          </Link>
        </p>
      </form>
    </Layout>
  );
}
