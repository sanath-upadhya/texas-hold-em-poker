import { useState } from 'react';
import { LoginPage as SignIn } from '@sanath-upadhya/auth';
import { Alert } from '@sanath-upadhya/ui';
import { takeSignOutNotice } from '../../core/auth/signOutNotice';
import { hasPendingInvite } from '../../core/privateTables/invite';

/** `@sanath-upadhya/auth`'s sign-in with the game's notices. */
export function LoginPage() {
  // Set by the profile page after deleting the account; shown once.
  const [accountDeleted] = useState(() => takeSignOutNotice() === 'accountDeleted');
  // Opened an invite link while signed out; the lobby takes them on to it after signing in.
  const [invited] = useState(hasPendingInvite);
  return (
    <SignIn
      notices={({ pending, failed }) => (
        <>
          {accountDeleted && !pending && !failed && (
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
        </>
      )}
    />
  );
}
