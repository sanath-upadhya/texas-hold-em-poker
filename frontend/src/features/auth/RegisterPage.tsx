import { useQuery } from '@tanstack/react-query';
import { useEffect, useState } from 'react';
import { RegisterPage as SignUp } from '@sanath-upadhya/auth';
import { TextField } from '@sanath-upadhya/ui';
import { useServices } from '../../app/services';
import { ApiError } from '../../core/api/errors';
import {
  clearPendingPersonalInvite,
  normalizePersonalCode,
  pendingPersonalInvite,
} from '../../core/invites/invites';
import { peekPendingInvite } from '../../core/privateTables/invite';
import { TERMS_REQUIRED } from '../../core/validation';
import { Avatar } from '../../ui/Avatar';
import { TermsCheckbox } from './TermsCheckbox';

/** `@sanath-upadhya/auth`'s sign-up with the game's invite banner, invite code and Terms. */
export function RegisterPage() {
  const { api } = useServices();

  const [acceptTerms, setAcceptTerms] = useState(false);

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

  return (
    <SignUp
      // The invite code went with the details, so this browser can forget it.
      onRegistered={clearPendingPersonalInvite}
      validateExtra={() => ({ acceptTerms: acceptTerms ? undefined : TERMS_REQUIRED })}
      extraValues={() => {
        const typed = normalizePersonalCode(typedCode);
        return {
          acceptTerms,
          inviteCode: typingCode && typed ? typed : (personalCode ?? undefined),
          tableInviteCode: tableCode ?? undefined,
        };
      }}
      top={
        invitedBy && (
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
        )
      }
      extraFields={({ errors, clearError }) => (
        <>
          {!(invitedBy && !invitedBy.tableName) &&
            (typingCode ? (
              <TextField
                label="Invite code (optional)"
                name="inviteCode"
                autoComplete="off"
                value={typedCode}
                onChange={(e) => {
                  setTypedCode(e.target.value);
                  clearError('inviteCode');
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
            checked={acceptTerms}
            onChange={(checked) => {
              setAcceptTerms(checked);
              clearError('acceptTerms');
            }}
            error={errors.acceptTerms}
          />
        </>
      )}
    />
  );
}
