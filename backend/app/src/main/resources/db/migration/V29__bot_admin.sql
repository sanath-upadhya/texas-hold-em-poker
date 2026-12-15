-- The brain each difficulty of bot plays with, as an admin picked it in the Bots tab. A missing
-- row means app.bot-learning.brains (Easy Rules, Medium and Hard Tuned).
CREATE TABLE bot_brain_settings (
    difficulty  VARCHAR(16)  PRIMARY KEY CHECK (difficulty IN ('EASY', 'MEDIUM', 'HARD')),
    brain       VARCHAR(16)  NOT NULL CHECK (brain IN ('RULES', 'TUNED', 'MODEL')),
    updated_by  UUID         REFERENCES users (id) ON DELETE SET NULL,
    updated_at  TIMESTAMPTZ  NOT NULL
);

-- Whether an admin paused the nightly tuning (one row at most).
CREATE TABLE bot_tuning_state (
    id          BOOLEAN      PRIMARY KEY DEFAULT TRUE CHECK (id),
    paused      BOOLEAN      NOT NULL,
    updated_by  UUID         REFERENCES users (id) ON DELETE SET NULL,
    updated_at  TIMESTAMPTZ  NOT NULL
);

-- Bot changes join the admin activity log. They have no target account; detail says what changed
-- ("Hard bots: Tuned → Rules").
ALTER TABLE admin_actions ALTER COLUMN target_id DROP NOT NULL;
ALTER TABLE admin_actions ADD COLUMN detail VARCHAR(200);
ALTER TABLE admin_actions DROP CONSTRAINT admin_actions_action_check;
ALTER TABLE admin_actions ADD CONSTRAINT admin_actions_action_check
    CHECK (action IN ('ROLE_CHANGE', 'CHIP_ADJUSTMENT', 'LOCK', 'UNLOCK', 'DELETE',
                      'BOT_BRAIN', 'BOT_ROLLBACK', 'BOT_TUNING_PAUSE', 'BOT_TUNING_RESUME'));
