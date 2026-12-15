-- Admin › Deploy. The deploy helper on the server (scripts/deploy-helper.sh, run every minute by a
-- systemd timer, outside the app) writes what's live and the newest released commit here, picks up
-- a requested deploy and runs scripts/deploy.sh, which records its progress. The app itself never
-- runs anything on the server: Deploy latest only adds a REQUESTED row.

-- One row: the helper's last check-in and what it saw.
CREATE TABLE deploy_helper (
    id                  SMALLINT     PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    seen_at             TIMESTAMPTZ  NOT NULL,
    live_version        VARCHAR(20),
    live_title          VARCHAR(300),
    live_pr             INTEGER,
    newest_version      VARCHAR(20),
    newest_commit       VARCHAR(40),
    newest_title        VARCHAR(300),
    newest_pr           INTEGER,
    newest_merged_at    TIMESTAMPTZ
);

-- The merges between the live commit and the newest release, newest first.
CREATE TABLE deploy_changes (
    position   INTEGER       PRIMARY KEY,
    pr         INTEGER,
    title      VARCHAR(300)  NOT NULL,
    migration  BOOLEAN       NOT NULL
);

-- Every deploy: requested in the app (requested_by) or run from the command line (NULL).
CREATE TABLE deploys (
    id            BIGSERIAL     PRIMARY KEY,
    version       VARCHAR(20)   NOT NULL,
    commit_sha    VARCHAR(40),
    status        VARCHAR(16)   NOT NULL
        CHECK (status IN ('REQUESTED', 'RUNNING', 'SUCCEEDED', 'FAILED', 'CANCELLED')),
    requested_by  UUID          REFERENCES users (id),
    note          VARCHAR(200),
    requested_at  TIMESTAMPTZ   NOT NULL,
    started_at    TIMESTAMPTZ,
    finished_at   TIMESTAMPTZ,
    step          SMALLINT,
    error         VARCHAR(500)
);
CREATE INDEX ix_deploys_newest ON deploys (id DESC);
-- At most one deploy waiting or running at a time.
CREATE UNIQUE INDEX ux_deploys_one_active ON deploys ((true)) WHERE status IN ('REQUESTED', 'RUNNING');

ALTER TABLE admin_actions DROP CONSTRAINT admin_actions_action_check;
ALTER TABLE admin_actions ADD CONSTRAINT admin_actions_action_check
    CHECK (action IN ('ROLE_CHANGE', 'CHIP_ADJUSTMENT', 'LOCK', 'UNLOCK', 'DELETE',
                      'BOT_BRAIN', 'BOT_ROLLBACK', 'BOT_TUNING_PAUSE', 'BOT_TUNING_RESUME', 'BOT_TUNING_RUN',
                      'DEPLOY', 'DEPLOY_CANCEL'));
