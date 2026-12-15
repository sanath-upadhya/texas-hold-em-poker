-- Tuned bot settings: every version of each difficulty's numbers (BotParams), newest in use when
-- the difficulty's brain is Tuned. Version 0 (the Rules numbers) lives in the code, not here.
CREATE TABLE bot_param_sets (
    id           BIGSERIAL    PRIMARY KEY,
    difficulty   VARCHAR(16)  NOT NULL CHECK (difficulty IN ('EASY', 'MEDIUM', 'HARD')),
    version      INT          NOT NULL CHECK (version >= 1),
    -- {"BLUFF_RATE": 0.09, ...}: every number the difficulty reads.
    params       JSONB        NOT NULL,
    -- TUNING: made by the nightly run; ROLLBACK: an admin went back to an older version's numbers.
    source       VARCHAR(16)  NOT NULL CHECK (source IN ('TUNING', 'ROLLBACK')),
    -- [{"param": "BLUFF_RATE", "from": 0.08, "to": 0.09}, ...] against the version before.
    changes      JSONB        NOT NULL,
    hands_used   INT          NOT NULL DEFAULT 0,
    test_result  TEXT,
    rolled_back_to INT,
    created_by   UUID         REFERENCES users (id) ON DELETE SET NULL,
    note         TEXT,
    created_at   TIMESTAMPTZ  NOT NULL,
    UNIQUE (difficulty, version)
);

-- One row per difficulty per nightly run, for the admin console's "last run" lines.
CREATE TABLE bot_tuning_runs (
    id               BIGSERIAL    PRIMARY KEY,
    difficulty       VARCHAR(16)  NOT NULL CHECK (difficulty IN ('EASY', 'MEDIUM', 'HARD')),
    ran_at           TIMESTAMPTZ  NOT NULL,
    outcome          VARCHAR(16)  NOT NULL CHECK (outcome IN ('CHANGED', 'NO_CHANGE', 'SKIPPED', 'FAILED')),
    hands_used       INT          NOT NULL DEFAULT 0,
    people_bb_per_100 DOUBLE PRECISION,
    version          INT,
    detail           TEXT         NOT NULL
);

CREATE INDEX bot_tuning_runs_ran_at ON bot_tuning_runs (ran_at);
