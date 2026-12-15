-- "Forgot password" requests waiting for their emailed code. One row per address. A request for an
-- address with no account gets a row too (user_id NULL, no email sent), so the API answers the
-- same either way and doesn't reveal which addresses have accounts.

CREATE TABLE password_resets (
    id                UUID         PRIMARY KEY,
    email             VARCHAR(255) NOT NULL,
    user_id           UUID         REFERENCES users (id) ON DELETE CASCADE,
    code_hash         VARCHAR(255) NOT NULL,   -- the emailed code, hashed
    expires_at        TIMESTAMPTZ  NOT NULL,   -- when the current code stops working
    attempts          INT          NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    last_sent_at      TIMESTAMPTZ  NOT NULL,   -- for the resend cooldown
    window_started_at TIMESTAMPTZ  NOT NULL,   -- start of the current hourly sending window
    sends_in_window   INT          NOT NULL CHECK (sends_in_window >= 1),
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX ux_password_resets_email ON password_resets (lower(email));
CREATE INDEX ix_password_resets_expires ON password_resets (expires_at);
