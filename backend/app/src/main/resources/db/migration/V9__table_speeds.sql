-- Per-table clock speeds. Every table has a speed (app.public-tables.speeds, e.g. normal or turbo)
-- and keeps its own clock, copied from the speed when the table opens so a config change doesn't
-- change running tables. NULL timings mean the server default (app.tables.action-timeout/time-bank).
ALTER TABLE poker_tables ADD COLUMN speed VARCHAR(16) NOT NULL DEFAULT 'normal';
ALTER TABLE poker_tables ADD COLUMN action_timeout_ms BIGINT;
ALTER TABLE poker_tables ADD COLUMN time_bank_ms BIGINT;

DROP INDEX ix_poker_tables_level;
CREATE INDEX ix_poker_tables_level ON poker_tables (stake_level, speed) WHERE status = 'OPEN';
