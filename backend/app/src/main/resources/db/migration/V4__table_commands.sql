-- The running hand's commands, one row per command, so a table can be rebuilt after a crash.
-- The first row of a hand (sequence 0) is its start and holds the table as it was just before.
-- Rows are deleted in the same transaction that writes the finished hand to the history tables.
CREATE TABLE table_commands (
    id              BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    table_id        BIGINT       NOT NULL REFERENCES poker_tables (id),
    hand_number     INT          NOT NULL CHECK (hand_number >= 1),
    sequence        INT          NOT NULL CHECK (sequence >= 0),
    command         JSONB        NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (table_id, hand_number, sequence)
);
