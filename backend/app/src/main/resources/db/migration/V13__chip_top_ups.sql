-- Free chip top-ups for players who run low: when the last one was claimed (one a day), and a
-- chip_transactions type for them so they can be told apart from other bonuses.
ALTER TABLE users ADD COLUMN last_top_up_at TIMESTAMPTZ;

ALTER TABLE chip_transactions DROP CONSTRAINT chip_transactions_type_check;
ALTER TABLE chip_transactions ADD CONSTRAINT chip_transactions_type_check
    CHECK (type IN ('DEPOSIT', 'BUY_IN', 'CASH_OUT', 'BONUS', 'ADJUSTMENT', 'TOP_UP'));
