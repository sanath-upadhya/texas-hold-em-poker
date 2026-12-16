-- Sign-up and forgot-password requests move to auth-starter (module migration "auth", baselined at
-- its V1 here). This makes the two tables match that V1:
--   pending_registrations: the game's own columns go into `details` (the starter keeps them as the
--     sign-up's details and gives them back when the account is made);
--   password_resets: user_id becomes account_id without a foreign key (accounts are the host's; a
--     deleted account's resets are removed on AccountDeletedEvent).
-- Rows waiting right now keep working.

ALTER TABLE pending_registrations ADD COLUMN details JSONB NOT NULL DEFAULT '{}';

UPDATE pending_registrations SET details = jsonb_strip_nulls(jsonb_build_object(
    'termsVersion', terms_version,
    'termsAcceptedAt', to_char(terms_accepted_at AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"'),
    'inviteCode', invite_code,
    'tableInviteCode', table_invite_code,
    'signupIpHash', signup_ip_hash));

ALTER TABLE pending_registrations
    DROP COLUMN terms_version,
    DROP COLUMN terms_accepted_at,
    DROP COLUMN invite_code,
    DROP COLUMN table_invite_code,
    DROP COLUMN signup_ip_hash;

ALTER TABLE password_resets DROP CONSTRAINT password_resets_user_id_fkey;
ALTER TABLE password_resets RENAME COLUMN user_id TO account_id;
