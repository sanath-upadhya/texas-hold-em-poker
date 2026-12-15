-- Hand history replays: blinds, antes and uncalled bets given back are saved as actions too, and
-- each bet keeps the player's total for the street (so "raises to 35", not "raises 25").
ALTER TABLE hand_actions DROP CONSTRAINT hand_actions_action_type_check;
ALTER TABLE hand_actions ADD CONSTRAINT hand_actions_action_type_check
    CHECK (action_type IN ('SMALL_BLIND', 'BIG_BLIND', 'ANTE', 'FOLD', 'CHECK', 'CALL', 'BET', 'RAISE',
                           'ALL_IN', 'RETURNED'));

-- The player's total bet this street after the action. NULL for antes, returns and older hands.
ALTER TABLE hand_actions ADD COLUMN street_total BIGINT CHECK (street_total >= 0);

-- A user's hand history, newest first.
CREATE INDEX ix_hand_players_user_hand ON hand_players (user_id, hand_id DESC);
DROP INDEX ix_hand_players_user;
