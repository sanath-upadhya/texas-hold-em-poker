-- Which server runs each table (milestone 3). A server claims a table whose lease is free or has
-- expired with one conditional UPDATE that also bumps epoch, renews it every few seconds, and
-- includes its epoch in every write for the table: a write whose epoch is no longer the lease's
-- fails, so a server that lost a table (paused, cut off) can never change it.
CREATE TABLE table_leases (
    table_id    BIGINT       PRIMARY KEY REFERENCES poker_tables (id) ON DELETE CASCADE,
    owner_node  VARCHAR(100),
    epoch       BIGINT       NOT NULL DEFAULT 0,
    expires_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX ix_table_leases_owner ON table_leases (owner_node);

INSERT INTO table_leases (table_id) SELECT id FROM poker_tables;

-- One row per running server, refreshed every few seconds (for monitoring and rebalancing).
CREATE TABLE server_nodes (
    node_id      VARCHAR(100) PRIMARY KEY,
    started_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_seen    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    table_count  INT          NOT NULL DEFAULT 0
);
