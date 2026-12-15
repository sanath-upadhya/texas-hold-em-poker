-- Invites: every player has a personal invite code (made the first time they look at it) for the
-- link /invite/{code}. Someone who signs up through it, or through a private table's /join link,
-- gets a referrals row naming who invited them, and the two become friends.
ALTER TABLE users ADD COLUMN invite_code VARCHAR(12);
CREATE UNIQUE INDEX users_invite_code_key ON users (invite_code);

-- Kept on the pending registration until the emailed code is verified.
ALTER TABLE pending_registrations ADD COLUMN invite_code VARCHAR(16);
ALTER TABLE pending_registrations ADD COLUMN table_invite_code VARCHAR(16);

-- One row per account that signed up through an invite; never changed after sign-up.
-- source: PERSONAL = the inviter's own link or code, TABLE = a private table's link (the host).
CREATE TABLE referrals (
    invitee_id        UUID         PRIMARY KEY REFERENCES users (id),
    inviter_id        UUID         NOT NULL REFERENCES users (id),
    source            VARCHAR(16)  NOT NULL CHECK (source IN ('PERSONAL', 'TABLE')),
    private_table_id  BIGINT       REFERENCES poker_tables (id) ON DELETE SET NULL,
    created_at        TIMESTAMPTZ  NOT NULL,
    CHECK (invitee_id <> inviter_id)
);
CREATE INDEX referrals_inviter_idx ON referrals (inviter_id, created_at DESC);
