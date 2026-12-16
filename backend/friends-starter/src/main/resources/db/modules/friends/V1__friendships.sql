-- Friendships: one row per pair of players, whichever asked. PENDING until the other player
-- accepts; declining, cancelling and removing a friend delete the row, so either player can ask
-- again later. User ids are plain UUIDs from the app's UserDirectory (no foreign key), and rows go
-- when either account is deleted (AccountDeletedEvent).
CREATE TABLE friendships (
    id            BIGSERIAL    PRIMARY KEY,
    requester_id  UUID         NOT NULL,
    addressee_id  UUID         NOT NULL,
    status        VARCHAR(16)  NOT NULL CHECK (status IN ('PENDING', 'ACCEPTED')),
    created_at    TIMESTAMPTZ  NOT NULL,
    accepted_at   TIMESTAMPTZ,
    CHECK (requester_id <> addressee_id)
);

CREATE UNIQUE INDEX ux_friendships_pair
    ON friendships (LEAST(requester_id, addressee_id), GREATEST(requester_id, addressee_id));
CREATE INDEX ix_friendships_requester ON friendships (requester_id, status);
CREATE INDEX ix_friendships_addressee ON friendships (addressee_id, status);
