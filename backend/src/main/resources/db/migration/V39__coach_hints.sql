-- The practice coach's switch per player: hints on their turn at a practice table and a note
-- after each move. On until they turn it off.
ALTER TABLE users ADD COLUMN coach_hints BOOLEAN NOT NULL DEFAULT TRUE;
