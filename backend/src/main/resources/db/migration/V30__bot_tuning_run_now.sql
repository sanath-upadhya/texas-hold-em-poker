-- "Run tuning now" in Admin › Bots: whether a tuning run is going on, on any server. A run that
-- started long ago (its server died) no longer counts as running (NightlyTuning.STALE_RUN).
ALTER TABLE bot_tuning_state ADD COLUMN running_since TIMESTAMPTZ;
ALTER TABLE bot_tuning_state ADD COLUMN running_node VARCHAR(64);

ALTER TABLE admin_actions DROP CONSTRAINT admin_actions_action_check;
ALTER TABLE admin_actions ADD CONSTRAINT admin_actions_action_check
    CHECK (action IN ('ROLE_CHANGE', 'CHIP_ADJUSTMENT', 'LOCK', 'UNLOCK', 'DELETE',
                      'BOT_BRAIN', 'BOT_ROLLBACK', 'BOT_TUNING_PAUSE', 'BOT_TUNING_RESUME', 'BOT_TUNING_RUN'));
