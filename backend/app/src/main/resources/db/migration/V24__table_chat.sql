-- Table chat: what seated players write at a public or private table. Kept for
-- app.table-chat.retention (then deleted by a daily job); players who join see the latest few.
-- user_id stays after an account is deleted (the account row is kept, anonymised), so old lines
-- show as "Deleted player".
CREATE TABLE table_chat_messages (
    id          BIGSERIAL     PRIMARY KEY,
    table_id    BIGINT        NOT NULL REFERENCES poker_tables (id) ON DELETE CASCADE,
    user_id     UUID          NOT NULL REFERENCES users (id),
    text        VARCHAR(500)  NOT NULL,
    created_at  TIMESTAMPTZ   NOT NULL
);

CREATE INDEX ix_table_chat_messages_table ON table_chat_messages (table_id, created_at DESC);
CREATE INDEX ix_table_chat_messages_created ON table_chat_messages (created_at);

-- Players someone muted: their chat is hidden for that someone at every table (the app filters
-- it out). The muted player isn't told. Rows go when either account is deleted.
CREATE TABLE chat_mutes (
    user_id        UUID         NOT NULL REFERENCES users (id),
    muted_user_id  UUID         NOT NULL REFERENCES users (id),
    created_at     TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (user_id, muted_user_id),
    CHECK (user_id <> muted_user_id)
);

-- FALSE when the player turned table chat off: the app hides the chat and speech bubbles.
ALTER TABLE users ADD COLUMN show_table_chat BOOLEAN NOT NULL DEFAULT TRUE;
