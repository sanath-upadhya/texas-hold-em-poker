-- auth-starter: sign-ups waiting for their emailed code, and "forgot password" requests.
-- A host whose database already has these tables (made by its own migrations) sets
-- module-migrations.modules.auth.baseline-version: 1 so this script is skipped.

-- An account row is only created once the emailed code is entered correctly; until then the
-- details live here. details = what the host keeps with the sign-up (terms, invite codes, ...).
CREATE TABLE pending_registrations (
    id                UUID         PRIMARY KEY,
    username          VARCHAR(32)  NOT NULL,
    email             VARCHAR(255) NOT NULL,
    password_hash     VARCHAR(255) NOT NULL,   -- the raw password is never stored
    code_hash         VARCHAR(255) NOT NULL,   -- the emailed code, hashed
    expires_at        TIMESTAMPTZ  NOT NULL,   -- when the current code stops working
    attempts          INT          NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    last_sent_at      TIMESTAMPTZ  NOT NULL,   -- for the resend cooldown
    window_started_at TIMESTAMPTZ  NOT NULL,   -- start of the current hourly sending window
    sends_in_window   INT          NOT NULL CHECK (sends_in_window >= 1),
    details           JSONB        NOT NULL DEFAULT '{}',
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- One waiting sign-up per address; signing up again updates it.
CREATE UNIQUE INDEX ux_pending_registrations_email ON pending_registrations (lower(email));
CREATE INDEX ix_pending_registrations_expires ON pending_registrations (expires_at);

-- One row per address. An address with no account gets a row too (account_id NULL, no email sent),
-- so the API answers the same either way. account_id has no foreign key: accounts are the host's.
CREATE TABLE password_resets (
    id                UUID         PRIMARY KEY,
    email             VARCHAR(255) NOT NULL,
    account_id        UUID,
    code_hash         VARCHAR(255) NOT NULL,
    expires_at        TIMESTAMPTZ  NOT NULL,
    attempts          INT          NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    last_sent_at      TIMESTAMPTZ  NOT NULL,
    window_started_at TIMESTAMPTZ  NOT NULL,
    sends_in_window   INT          NOT NULL CHECK (sends_in_window >= 1),
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX ux_password_resets_email ON password_resets (lower(email));
CREATE INDEX ix_password_resets_expires ON password_resets (expires_at);
