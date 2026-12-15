-- Registrations waiting for their email address to be verified. A user row is only created once
-- the emailed code is entered correctly; until then the details live here.

CREATE TABLE pending_registrations (
    id                UUID         PRIMARY KEY,
    username          VARCHAR(32)  NOT NULL,
    email             VARCHAR(255) NOT NULL,
    password_hash     VARCHAR(255) NOT NULL,   -- BCrypt; the raw password is never stored
    code_hash         VARCHAR(255) NOT NULL,   -- the emailed code, hashed
    expires_at        TIMESTAMPTZ  NOT NULL,   -- when the current code stops working
    attempts          INT          NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    last_sent_at      TIMESTAMPTZ  NOT NULL,   -- for the resend cooldown
    window_started_at TIMESTAMPTZ  NOT NULL,   -- start of the current hourly sending window
    sends_in_window   INT          NOT NULL CHECK (sends_in_window >= 1),
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- One pending registration per address; registering again updates it.
CREATE UNIQUE INDEX ux_pending_registrations_email ON pending_registrations (lower(email));
CREATE INDEX ix_pending_registrations_expires ON pending_registrations (expires_at);
