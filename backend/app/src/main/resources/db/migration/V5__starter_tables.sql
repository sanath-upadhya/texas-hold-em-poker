-- Three open tables so the lobby has somewhere to play until server-managed public tables arrive
-- (milestone 4). Play chips only; new accounts start with 50,000.
INSERT INTO poker_tables (name, max_seats, small_blind, big_blind, ante, min_buy_in, max_buy_in) VALUES
    ('Penny Lane',  6,  1,   2,   0,   40,   200),
    ('Main Street', 9,  5,   10,  0,   200,  1000),
    ('High Rollers', 6, 50,  100, 0,   2000, 10000);
