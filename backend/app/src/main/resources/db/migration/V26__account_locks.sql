-- Accounts an admin locked: they can't sign in, their tokens and table socket are refused, and
-- the server running their table stands them up once their hand ends. NULL = not locked.
ALTER TABLE users ADD COLUMN locked_at TIMESTAMPTZ;

-- Lock, unlock and delete join the admin activity log.
ALTER TABLE admin_actions DROP CONSTRAINT admin_actions_action_check;
ALTER TABLE admin_actions ADD CONSTRAINT admin_actions_action_check
    CHECK (action IN ('ROLE_CHANGE', 'CHIP_ADJUSTMENT', 'LOCK', 'UNLOCK', 'DELETE'));
