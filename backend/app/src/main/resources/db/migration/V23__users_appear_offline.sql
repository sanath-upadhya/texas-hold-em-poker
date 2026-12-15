-- Set while the player chose "Appear offline": friends then see them as offline, with "Last seen"
-- no later than this. NULL = friends see their real status.
ALTER TABLE users ADD COLUMN appear_offline_since TIMESTAMPTZ;
