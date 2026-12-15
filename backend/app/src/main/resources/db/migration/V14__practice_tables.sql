-- Practice tables run in memory on one server and keep no chips or hands. This row only says
-- which server runs a player's practice table, so any server can pass the player's moves on.
-- The table's id in the API is minus the row's id, so it never clashes with a real table.
CREATE SEQUENCE practice_table_ids;

CREATE TABLE practice_tables (
    id          BIGINT       PRIMARY KEY DEFAULT nextval('practice_table_ids'),
    user_id     UUID         NOT NULL UNIQUE REFERENCES users (id) ON DELETE CASCADE,
    owner_node  VARCHAR(100) NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX practice_tables_owner_node ON practice_tables (owner_node);
