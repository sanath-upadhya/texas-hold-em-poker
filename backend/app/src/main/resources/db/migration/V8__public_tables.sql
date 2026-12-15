-- Server-managed public tables (milestone 4). Each managed table belongs to a stake level from
-- the app's configuration (app.public-tables.levels); the table manager opens another table at a
-- level when its tables fill up and closes extra ones that have been empty for a while.
ALTER TABLE poker_tables ADD COLUMN stake_level VARCHAR(32);
-- When the table last became empty (no seated players), kept by the table manager.
ALTER TABLE poker_tables ADD COLUMN empty_since TIMESTAMPTZ;

CREATE INDEX ix_poker_tables_level ON poker_tables (stake_level) WHERE status = 'OPEN';

-- The three starter tables become the first table of each level.
UPDATE poker_tables SET stake_level = 'micro' WHERE name = 'Penny Lane' AND small_blind = 1 AND big_blind = 2;
UPDATE poker_tables SET stake_level = 'low' WHERE name = 'Main Street' AND small_blind = 5 AND big_blind = 10;
UPDATE poker_tables SET stake_level = 'high' WHERE name = 'High Rollers' AND small_blind = 50 AND big_blind = 100;

-- Jobs that one server at a time does for the whole cluster (the table manager), held like a
-- table lease: the holder renews it, and another server takes it over once it runs out.
CREATE TABLE cluster_roles (
    role        VARCHAR(64)  PRIMARY KEY,
    owner_node  VARCHAR(100),
    expires_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
