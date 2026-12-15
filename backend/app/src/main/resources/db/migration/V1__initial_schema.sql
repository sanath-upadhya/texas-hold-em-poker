-- Initial schema for Texas Hold'em.
-- Chip amounts are BIGINT (matching Java long). Cards are 2-character codes, e.g. 'As', 'Td'.
-- Enum-like columns are VARCHAR + CHECK so new values only need a migration, not a type change.

-- ---------------------------------------------------------------------------
-- Accounts and chips
-- ---------------------------------------------------------------------------

CREATE TABLE users (
    id              UUID         PRIMARY KEY,
    username        VARCHAR(32)  NOT NULL,
    email           VARCHAR(255) NOT NULL,
    password_hash   VARCHAR(255) NOT NULL,
    chip_balance    BIGINT       NOT NULL DEFAULT 0 CHECK (chip_balance >= 0),
    version         BIGINT       NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Case-insensitive uniqueness so "Alice" and "alice" can't both register.
CREATE UNIQUE INDEX ux_users_username ON users (lower(username));
CREATE UNIQUE INDEX ux_users_email    ON users (lower(email));

CREATE TABLE poker_tables (
    id              BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name            VARCHAR(64)  NOT NULL,
    max_seats       INT          NOT NULL CHECK (max_seats BETWEEN 2 AND 10),
    small_blind     BIGINT       NOT NULL CHECK (small_blind > 0),
    big_blind       BIGINT       NOT NULL,
    ante            BIGINT       NOT NULL DEFAULT 0 CHECK (ante >= 0),
    min_buy_in      BIGINT       NOT NULL,
    max_buy_in      BIGINT       NOT NULL,
    status          VARCHAR(16)  NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'CLOSED')),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CHECK (big_blind >= small_blind),
    CHECK (min_buy_in >= big_blind),
    CHECK (max_buy_in >= min_buy_in)
);

CREATE TABLE chip_transactions (
    id              BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id         UUID         NOT NULL REFERENCES users (id),
    type            VARCHAR(16)  NOT NULL
                    CHECK (type IN ('DEPOSIT', 'BUY_IN', 'CASH_OUT', 'BONUS', 'ADJUSTMENT')),
    amount          BIGINT       NOT NULL CHECK (amount <> 0),
    balance_after   BIGINT       NOT NULL CHECK (balance_after >= 0),
    table_id        BIGINT       REFERENCES poker_tables (id),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX ix_chip_transactions_user ON chip_transactions (user_id, created_at);

-- ---------------------------------------------------------------------------
-- Seating
-- ---------------------------------------------------------------------------

CREATE TABLE table_seats (
    id              BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    table_id        BIGINT       NOT NULL REFERENCES poker_tables (id),
    seat_index      INT          NOT NULL CHECK (seat_index BETWEEN 0 AND 9),
    user_id         UUID         NOT NULL REFERENCES users (id),
    stack           BIGINT       NOT NULL CHECK (stack >= 0),
    status          VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'SITTING_OUT')),
    joined_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (table_id, seat_index),
    UNIQUE (table_id, user_id)
);

CREATE INDEX ix_table_seats_user ON table_seats (user_id);

-- ---------------------------------------------------------------------------
-- Hand history (written once, when a hand finishes)
-- ---------------------------------------------------------------------------

CREATE TABLE hands (
    id              BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    table_id        BIGINT       NOT NULL REFERENCES poker_tables (id),
    hand_number     INT          NOT NULL CHECK (hand_number >= 1),
    dealer_seat     INT          NOT NULL CHECK (dealer_seat BETWEEN 0 AND 9),
    small_blind     BIGINT       NOT NULL,
    big_blind       BIGINT       NOT NULL,
    ante            BIGINT       NOT NULL DEFAULT 0,
    board           VARCHAR(10)  NOT NULL DEFAULT '' CHECK (length(board) IN (0, 6, 8, 10)),
    started_at      TIMESTAMPTZ  NOT NULL,
    ended_at        TIMESTAMPTZ,
    UNIQUE (table_id, hand_number)
);

CREATE INDEX ix_hands_table_started ON hands (table_id, started_at);

CREATE TABLE hand_players (
    id              BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    hand_id         BIGINT       NOT NULL REFERENCES hands (id) ON DELETE CASCADE,
    user_id         UUID         NOT NULL REFERENCES users (id),
    seat_index      INT          NOT NULL CHECK (seat_index BETWEEN 0 AND 9),
    starting_stack  BIGINT       NOT NULL CHECK (starting_stack >= 0),
    hole_cards      VARCHAR(4) CHECK (length(hole_cards) = 4),
    final_status    VARCHAR(16)  NOT NULL
                    CHECK (final_status IN ('FOLDED', 'SHOWDOWN', 'WON_UNCONTESTED')),
    hand_rank       VARCHAR(16)
                    CHECK (hand_rank IN ('HIGH_CARD', 'ONE_PAIR', 'TWO_PAIR', 'THREE_OF_A_KIND',
                                         'STRAIGHT', 'FLUSH', 'FULL_HOUSE', 'FOUR_OF_A_KIND',
                                         'STRAIGHT_FLUSH', 'ROYAL_FLUSH')),
    net_result      BIGINT       NOT NULL,
    UNIQUE (hand_id, user_id),
    UNIQUE (hand_id, seat_index)
);

CREATE INDEX ix_hand_players_user ON hand_players (user_id);

CREATE TABLE hand_actions (
    id              BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    hand_id         BIGINT       NOT NULL REFERENCES hands (id) ON DELETE CASCADE,
    sequence        INT          NOT NULL CHECK (sequence >= 1),
    user_id         UUID         NOT NULL REFERENCES users (id),
    betting_round   VARCHAR(16)  NOT NULL
                    CHECK (betting_round IN ('PRE_FLOP', 'FLOP', 'TURN', 'RIVER')),
    action_type     VARCHAR(16)  NOT NULL
                    CHECK (action_type IN ('FOLD', 'CHECK', 'CALL', 'BET', 'RAISE', 'ALL_IN')),
    amount          BIGINT       NOT NULL DEFAULT 0 CHECK (amount >= 0),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (hand_id, sequence)
);

CREATE TABLE pots (
    id              BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    hand_id         BIGINT       NOT NULL REFERENCES hands (id) ON DELETE CASCADE,
    pot_index       INT          NOT NULL CHECK (pot_index >= 0),
    amount          BIGINT       NOT NULL CHECK (amount >= 0),
    UNIQUE (hand_id, pot_index)
);

CREATE TABLE pot_winners (
    id              BIGINT       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    pot_id          BIGINT       NOT NULL REFERENCES pots (id) ON DELETE CASCADE,
    user_id         UUID         NOT NULL REFERENCES users (id),
    amount_won      BIGINT       NOT NULL CHECK (amount_won > 0),
    UNIQUE (pot_id, user_id)
);

CREATE INDEX ix_pot_winners_user ON pot_winners (user_id);
