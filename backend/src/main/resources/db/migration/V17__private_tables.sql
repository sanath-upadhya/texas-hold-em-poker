-- Private tables: a player (the host) opens a table that only people with its invite code can
-- see and join. A table is private when host_user_id is set. The invite code changes when the
-- host makes a new link (the old one stops working); players who joined stay members.
ALTER TABLE poker_tables ADD COLUMN host_user_id UUID REFERENCES users (id);
ALTER TABLE poker_tables ADD COLUMN invite_code VARCHAR(12);
-- Set when the host closes the table: the hand plays out, then everyone is cashed out.
ALTER TABLE poker_tables ADD COLUMN close_requested_at TIMESTAMPTZ;

CREATE UNIQUE INDEX ux_poker_tables_invite_code ON poker_tables (invite_code) WHERE invite_code IS NOT NULL;
CREATE INDEX ix_poker_tables_host ON poker_tables (host_user_id) WHERE status = 'OPEN';

-- Who may see and play at a private table: the host and everyone who joined with a code.
CREATE TABLE private_table_members (
    table_id    BIGINT       NOT NULL REFERENCES poker_tables (id) ON DELETE CASCADE,
    user_id     UUID         NOT NULL REFERENCES users (id),
    joined_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (table_id, user_id)
);

CREATE INDEX ix_private_table_members_user ON private_table_members (user_id);
