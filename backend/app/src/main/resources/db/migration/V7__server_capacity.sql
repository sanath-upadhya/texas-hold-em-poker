-- How many tables each server may run, so rebalancing counts only servers that take tables.
ALTER TABLE server_nodes ADD COLUMN max_tables INT NOT NULL DEFAULT 100;
