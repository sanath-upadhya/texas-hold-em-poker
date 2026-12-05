-- Leaderboards add up the hands that ended in a week or month.
CREATE INDEX ix_hands_ended_at ON hands (ended_at);
