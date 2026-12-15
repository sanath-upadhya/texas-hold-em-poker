-- Friends: a player sends a friend request by username; the other player accepts (ACCEPTED) or
-- declines. One row per pair of players whichever way round, so there are never two requests
-- between the same two. Declining, cancelling and removing a friend delete the row, so either
-- player can ask again later. Rows go when either account is deleted.
CREATE TABLE friendships (
    id            BIGSERIAL    PRIMARY KEY,
    requester_id  UUID         NOT NULL REFERENCES users (id),
    addressee_id  UUID         NOT NULL REFERENCES users (id),
    status        VARCHAR(16)  NOT NULL CHECK (status IN ('PENDING', 'ACCEPTED')),
    created_at    TIMESTAMPTZ  NOT NULL,
    accepted_at   TIMESTAMPTZ,
    CHECK (requester_id <> addressee_id)
);

CREATE UNIQUE INDEX ux_friendships_pair
    ON friendships (LEAST(requester_id, addressee_id), GREATEST(requester_id, addressee_id));
CREATE INDEX ix_friendships_requester ON friendships (requester_id, status);
CREATE INDEX ix_friendships_addressee ON friendships (addressee_id, status);
