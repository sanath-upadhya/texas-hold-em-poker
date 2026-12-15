-- The guided tours (user/Tour ids) the player has finished or closed, so the app starts each one by
-- itself at most once per account. Accounts from before the tours existed count as having seen the
-- ones that start by themselves: they only get a tour when they ask for it (the ? button).
ALTER TABLE users ADD COLUMN tours_seen TEXT[] NOT NULL DEFAULT '{}';
UPDATE users SET tours_seen = ARRAY['lobby', 'table'];
