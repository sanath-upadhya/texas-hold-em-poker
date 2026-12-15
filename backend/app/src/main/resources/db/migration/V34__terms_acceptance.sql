-- Which version of the Terms and Privacy policy (legal/LegalTerms.VERSION) each player agreed to,
-- and when. Set at sign-up (ticked on the form, kept on the pending registration until the code is
-- verified) or from the app's "Please accept" dialog. NULL = never accepted (accounts from before
-- the terms existed): the app asks them once.
ALTER TABLE users ADD COLUMN terms_version VARCHAR(32);
ALTER TABLE users ADD COLUMN terms_accepted_at TIMESTAMPTZ;

ALTER TABLE pending_registrations ADD COLUMN terms_version VARCHAR(32);
ALTER TABLE pending_registrations ADD COLUMN terms_accepted_at TIMESTAMPTZ;
