-- Sign-ups per day on the Analytics tab (hands(ended_at) is already indexed by V16).
CREATE INDEX ix_users_created_at ON users (created_at);
