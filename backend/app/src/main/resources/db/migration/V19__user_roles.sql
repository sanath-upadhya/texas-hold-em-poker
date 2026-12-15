-- What an account may do beyond playing. Every account plays; ANALYTICS also sees the site-wide
-- analytics, and ADMIN can do everything ANALYTICS can (plus the admin console, later).
-- Set with scripts/set-role.sh until there is an admin console.
ALTER TABLE users
    ADD COLUMN role VARCHAR(16) NOT NULL DEFAULT 'PLAYER'
        CHECK (role IN ('PLAYER', 'ANALYTICS', 'ADMIN'));
