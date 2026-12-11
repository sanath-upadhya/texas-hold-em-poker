import { useMutation, useQuery } from '@tanstack/react-query';
import { useEffect, useState, type FormEvent } from 'react';
import { Link, useNavigate } from 'react-router';
import { useServices } from '../../app/services';
import { ApiError } from '../../core/api/errors';
import type { RegisterRequest } from '../../core/api/types';
import { fromResponse, savePendingRegistration } from '../../core/auth/pendingRegistration';
import {
  clearPendingPersonalInvite,
  normalizePersonalCode,
  pendingPersonalInvite,
} from '../../core/invites/invites';
import { peekPendingInvite } from '../../core/privateTables/invite';
import { validateRegistration, type FieldErrors } from '../../core/validation';
import { Alert } from '../../ui/Alert';
import { Avatar } from '../../ui/Avatar';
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

  // An invite link opened before coming here: a player's own (/invite) or a private table's (/join).
  const [savedPersonalCode] = useState(pendingPersonalInvite);
  const [tableCode] = useState(peekPendingInvite);
  const bannerCode = savedPersonalCode ?? tableCode;
  const inviter = useQuery({
    queryKey: ['inviter', bannerCode],
    queryFn: () => api.inviter(bannerCode ?? ''),
    enabled: bannerCode !== null,
    retry: false,
  });
  const inviteGone = inviter.error instanceof ApiError && inviter.error.status === 404;
  // A personal link that stopped working (replaced, or the account is gone) isn't sent, and this
  // browser forgets it.
  const personalCode = inviteGone ? null : savedPersonalCode;
  useEffect(() => {
    if (inviteGone && savedPersonalCode) clearPendingPersonalInvite();
  }, [inviteGone, savedPersonalCode]);
  const invitedBy = inviter.data && !inviteGone ? inviter.data : null;
  const [typingCode, setTypingCode] = useState(false);
  const [typedCode, setTypedCode] = useState('');

  const mutation = useMutation({
    mutationFn: api.register,
    onSuccess: (pending) => {
      // No account yet: it's created once the emailed code is verified. The invite code went
      // with the details, so this browser can forget it.
      savePendingRegistration(fromResponse(pending));
      clearPendingPersonalInvite();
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
      const typed = normalizePersonalCode(typedCode);
      mutation.mutate({
        ...form,
        username: form.username.trim(),
        email: form.email.trim(),
        inviteCode: typingCode && typed ? typed : (personalCode ?? undefined),
        tableInviteCode: tableCode ?? undefined,
      });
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
        {invitedBy && (
          <div
            role="status"
            className="flex items-center gap-3 rounded-lg border border-accent/50 bg-accent/10 px-3 py-2.5 text-[15px] text-text"
          >
            <Avatar avatar={invitedBy.avatar} username={invitedBy.username} className="size-10" />
            <p>
              <span className="font-semibold">{invitedBy.username}</span>{' '}
              {invitedBy.tableName ? (
                <>
                  invited you to their private table{' '}
                  <span className="font-semibold">{invitedBy.tableName}</span>. Create an account to
                  join it.
                </>
              ) : (
                <>invited you to Hold'em. You'll be friends as soon as you sign up.</>
              )}
            </p>
          </div>
        )}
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
        {!(invitedBy && !invitedBy.tableName) &&
          (typingCode ? (
            <TextField
              label="Invite code (optional)"
              name="inviteCode"
              autoComplete="off"
              value={typedCode}
              onChange={(e) => {
                setTypedCode(e.target.value);
                setErrors((errs) => ({ ...errs, inviteCode: undefined }));
              }}
              hint="From a friend who plays here"
              error={errors.inviteCode}
            />
          ) : (
            <button
              type="button"
              onClick={() => setTypingCode(true)}
              className="-my-2 min-h-11 self-start text-[15px] font-semibold text-accent hover:text-accent-hover"
            >
              Have an invite code?
            </button>
          ))}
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
