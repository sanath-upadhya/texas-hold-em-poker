-- chat-starter's tables. User ids are plain UUIDs with no foreign key (accounts are the host's,
-- seen through UserDirectory); a deleted account's messages stay and show as "Deleted player",
-- its mutes go (AccountDeletedEvent).

-- What players write in a room (the host's key, e.g. a table's id). Deleted after chat.retention.
CREATE TABLE chat_messages (
    id          BIGSERIAL     PRIMARY KEY,
    room        VARCHAR(64)   NOT NULL,
    user_id     UUID          NOT NULL,
    text        VARCHAR(500)  NOT NULL,
    created_at  TIMESTAMPTZ   NOT NULL
);

CREATE INDEX ix_chat_messages_room ON chat_messages (room, created_at DESC);
CREATE INDEX ix_chat_messages_created ON chat_messages (created_at);

-- Players someone muted: their messages are hidden for that someone in every room (the host
-- filters them out). The muted player isn't told.
CREATE TABLE chat_mutes (
    user_id        UUID         NOT NULL,
    muted_user_id  UUID         NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (user_id, muted_user_id),
    CHECK (user_id <> muted_user_id)
);
