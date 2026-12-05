-- Practice hands, saved so the bots can learn from how they did against people. Nothing in a row
-- says who the person was: the hand JSON marks their seat "human" only. Rows are deleted after
-- app.bot-learning.retention (PracticeHandLog.purge). Never shown in hand history or the leaderboard.
CREATE TABLE bot_hands (
    id         BIGSERIAL   PRIMARY KEY,
    played_at  TIMESTAMPTZ NOT NULL,
    big_blind  BIGINT      NOT NULL,
    players    SMALLINT    NOT NULL,
    -- The person's chips won (or lost, negative) in the hand.
    human_net  BIGINT      NOT NULL,
    -- Seats (bot difficulty, style, brain, settings version), cards, actions and results.
    hand       JSONB       NOT NULL
);

CREATE INDEX bot_hands_played_at ON bot_hands (played_at);
