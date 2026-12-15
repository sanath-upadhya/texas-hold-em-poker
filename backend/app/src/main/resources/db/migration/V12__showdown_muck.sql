-- Showdown choices: a player who can't win any pot at showdown mucks (cards stay hidden), and a
-- player whose cards stayed hidden may show them after the hand.
ALTER TABLE hand_players DROP CONSTRAINT hand_players_final_status_check;
ALTER TABLE hand_players ADD CONSTRAINT hand_players_final_status_check
    CHECK (final_status IN ('FOLDED', 'SHOWDOWN', 'MUCKED', 'WON_UNCONTESTED'));

-- True if the other players saw the hole cards (at showdown, or shown after the hand).
ALTER TABLE hand_players ADD COLUMN cards_shown BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE hand_players SET cards_shown = TRUE WHERE final_status = 'SHOWDOWN';
