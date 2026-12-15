-- When the player last used the app (any signed-in request), at most a minute out of date. Friends
-- see a player as online while this is recent, and "Last seen ..." after that.
ALTER TABLE users ADD COLUMN last_seen_at TIMESTAMPTZ;
