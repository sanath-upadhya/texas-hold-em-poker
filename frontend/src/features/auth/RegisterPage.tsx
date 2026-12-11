import { useMutation } from '@tanstack/react-query';
import { useState, type FormEvent } from 'react';
import { Link, useNavigate } from 'react-router';
import { useServices } from '../../app/services';
import { ApiError } from '../../core/api/errors';
import type { RegisterRequest } from '../../core/api/types';
import { fromResponse, savePendingRegistration } from '../../core/auth/pendingRegistration';
import { validateRegistration, type FieldErrors } from '../../core/validation';
import { Alert } from '../../ui/Alert';
import { Button } from '../../ui/Button';
import { TextField } from '../../ui/TextField';
import { AuthLayout } from './AuthLayout';
import { TermsCheckbox } from './TermsCheckbox';

export function RegisterPage() {
  const { api } = useServices();
  const navigate = useNavigate();

  const [form, setForm] = useState<RegisterRequest>({
    username: '',
    email: '',
    password: '',
    acceptTerms: false,
  });
  const [errors, setErrors] = useState<FieldErrors<RegisterRequest>>({});

  const mutation = useMutation({
    mutationFn: api.register,
    onSuccess: (pending) => {
      // No account yet: it's created once the emailed code is verified.
      savePendingRegistration(fromResponse(pending));
      navigate('/register/verify');
    },
    onError: (error) => {
      if (!(error instanceof ApiError)) return;
      if (error.status === 400) setErrors(error.fieldErrors);
      if (error.status === 409 && error.field) setErrors({ [error.field]: error.message });
    },
  });

  const update =
    (field: 'username' | 'email' | 'password') => (e: React.ChangeEvent<HTMLInputElement>) => {
      setForm((f) => ({ ...f, [field]: e.target.value }));
      setErrors((errs) => ({ ...errs, [field]: undefined }));
    };

  function onSubmit(event: FormEvent) {
    event.preventDefault();
    const found = validateRegistration(form);
    setErrors(found);
    if (Object.keys(found).length === 0) {
      mutation.mutate({ ...form, username: form.username.trim(), email: form.email.trim() });
    }
  }

  // Field errors are shown on the fields; anything else (network, 5xx) goes in the banner.
  const handled = mutation.error instanceof ApiError && [400, 409].includes(mutation.error.status);
  const formError = mutation.error && !handled ? mutation.error.message : undefined;

  return (
    <AuthLayout>
      <form onSubmit={onSubmit} noValidate className="flex flex-col gap-[18px]">
        <div className="flex flex-col gap-1.5">
          <h2 className="text-[26px] font-bold tracking-tight">Create your account</h2>
          <p className="text-[15px] text-muted">
            We'll email you a code to confirm your address. You'll get 50,000 play chips to start.
          </p>
        </div>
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
        <TermsCheckbox
          checked={form.acceptTerms}
          onChange={(acceptTerms) => {
            setForm((f) => ({ ...f, acceptTerms }));
            setErrors((errs) => ({ ...errs, acceptTerms: undefined }));
          }}
          error={errors.acceptTerms}
        />
        <Button type="submit" loading={mutation.isPending} className="h-12 text-base">
          Create account
        </Button>
        <p className="text-center text-sm text-muted">
          Already have an account?{' '}
          <Link to="/login" className="font-semibold text-accent hover:text-accent-hover">
            Sign in
          </Link>
        </p>
      </form>
    </AuthLayout>
  );
}
