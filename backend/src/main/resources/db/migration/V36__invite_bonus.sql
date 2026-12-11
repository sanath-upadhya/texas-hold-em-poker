-- Invite bonus: the inviter gets app.invites.bonus-chips once the new player has played
-- app.invites.hands-needed hands at public or private tables (hands with the inviter don't count).
--   WAITING   counting hands (until wait-for after sign-up, then EXPIRED)
--   PAID      bonus_chips went to the inviter
--   HELD      a check flagged it (reason); waits for an admin
--   NOT_PAID  reason says why: SELF (same email), CAP (monthly limit), INVITER_GONE / PLAYER_GONE
--             (deleted or locked), BONUS_OFF (bonuses switched off)
--   EXPIRED   not enough hands in time
ALTER TABLE referrals ADD COLUMN state VARCHAR(16) NOT NULL DEFAULT 'WAITING'
    CHECK (state IN ('WAITING', 'PAID', 'HELD', 'NOT_PAID', 'EXPIRED'));
ALTER TABLE referrals ADD COLUMN reason VARCHAR(16)
    CHECK (reason IN ('SELF', 'SAME_IP', 'MANY_FROM_IP', 'CAP', 'INVITER_GONE', 'PLAYER_GONE', 'BONUS_OFF'));
ALTER TABLE referrals ADD COLUMN hands_counted INT NOT NULL DEFAULT 0;
ALTER TABLE referrals ADD COLUMN bonus_chips BIGINT;
ALTER TABLE referrals ADD COLUMN decided_at TIMESTAMPTZ;
-- Keyed hash (never the address itself) of where the account signed up from; cleared after
-- app.invites.ip-retention.
ALTER TABLE referrals ADD COLUMN signup_ip_hash VARCHAR(64);
-- The inviter's lobby notices: "X joined" and "+2,000 chips", until dismissed.
ALTER TABLE referrals ADD COLUMN joined_seen BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE referrals ADD COLUMN paid_seen BOOLEAN NOT NULL DEFAULT FALSE;
CREATE INDEX referrals_waiting_idx ON referrals (created_at) WHERE state = 'WAITING';
CREATE INDEX referrals_ip_idx ON referrals (signup_ip_hash, created_at) WHERE signup_ip_hash IS NOT NULL;

-- Keyed hash of the address of the player's last login, to spot an inviter signing up their own
-- second account; cleared after app.invites.ip-retention.
ALTER TABLE users ADD COLUMN last_login_ip_hash VARCHAR(64);
ALTER TABLE users ADD COLUMN last_login_ip_at TIMESTAMPTZ;

ALTER TABLE pending_registrations ADD COLUMN signup_ip_hash VARCHAR(64);

ALTER TABLE chip_transactions DROP CONSTRAINT chip_transactions_type_check;
ALTER TABLE chip_transactions ADD CONSTRAINT chip_transactions_type_check
    CHECK (type IN ('DEPOSIT', 'BUY_IN', 'CASH_OUT', 'BONUS', 'ADJUSTMENT', 'TOP_UP', 'INVITE_BONUS'));
