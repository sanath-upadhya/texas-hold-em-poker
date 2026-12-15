-- Each player has one of the preset avatars (see the Avatar enum). New accounts get a random one;
-- existing accounts get a random one here.
ALTER TABLE users ADD COLUMN avatar VARCHAR(32);

UPDATE users
SET avatar = (ARRAY['SPADE', 'HEART', 'DIAMOND', 'CLUB', 'CHIP', 'ACE', 'DEALER', 'CROWN',
                    'FOX', 'OWL', 'CAT', 'BEAR', 'PANDA', 'SHARK', 'FROG', 'PENGUIN'])
             [1 + floor(random() * 16)::int];

ALTER TABLE users ALTER COLUMN avatar SET NOT NULL;
