-- Invites by username: the host of a private table invites a player, who sees the invite in the
-- lobby and joins (becomes a member) or declines. One row per table and player; inviting again
-- after a decline or once it lapsed (app.private-tables.invite-expiry) resets sent_at.
-- Joined = the player is in private_table_members (also if they came in with the link).
CREATE TABLE private_table_invites (
    id           BIGSERIAL    PRIMARY KEY,
    table_id     BIGINT       NOT NULL REFERENCES poker_tables (id) ON DELETE CASCADE,
    user_id      UUID         NOT NULL REFERENCES users (id),
    invited_by   UUID         NOT NULL REFERENCES users (id),
    sent_at      TIMESTAMPTZ  NOT NULL,
    declined_at  TIMESTAMPTZ,
    UNIQUE (table_id, user_id)
);

CREATE INDEX ix_private_table_invites_user ON private_table_invites (user_id, sent_at);
