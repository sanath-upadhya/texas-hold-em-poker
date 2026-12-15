-- Each player's own practice hands, kept so the Coach can show them how they play. Unlike
-- bot_hands (anonymous, for the bots), every row names its player. Rows are deleted after
-- app.coach.practice-retention (PracticeHandHistory.purge) and when the account is deleted.
CREATE TABLE practice_hand_history (
    id          BIGSERIAL   PRIMARY KEY,
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    played_at   TIMESTAMPTZ NOT NULL,
    big_blind   BIGINT      NOT NULL CHECK (big_blind > 0),
    -- The player's chips won (or lost, negative) in the hand.
    net_result  BIGINT      NOT NULL,
    -- The same layout as bot_hands.hand (PracticeHandLog.StoredHand): the player's seat is "human".
    hand        JSONB       NOT NULL
);

-- A player's practice hands, newest first.
CREATE INDEX ix_practice_hand_history_user ON practice_hand_history (user_id, played_at DESC, id DESC);
CREATE INDEX ix_practice_hand_history_played_at ON practice_hand_history (played_at);
