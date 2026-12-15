# Training the bots' model

Python code that teaches the practice bots a strategy by playing ("Model" in Admin › Bots).

- `holdem/` is a copy of the game rules (`engine/TableEngine.java`, `engine/HandEvaluator.java`)
  for training to play millions of hands without the backend. It has to behave exactly like the
  Java engine. `tests/` replays fixtures made by the real engine and checks every event matches.
- `holdem/records.py` reads recorded hands, replays each one on the engine, and lists every
  decision a player made along with what they could see at the time.
- `holdem/features.py` is what the model sees (54 numbers per decision, from the player's own
  view only, including how the hand has gone so far) and what it can do (fold, check/call, raise min / half pot / pot / two pots, all in).
  The backend builds the same numbers (`ModelFeatures`, checked against `fixtures/features.jsonl`).
- `holdem/model.py` is the model: a small network (two layers of 256) with a score per action and
  a guess of what the hand is worth. It picks among the legal actions at random in proportion to
  the scores, so it mixes its play.
- `holdem/train.py` trains it in two stages:
  1. **Head start**: copy the moves in recorded hands (Hard bots and people count most), so the
     model starts out playing roughly like them instead of at random.
  2. **Self-play**: play hands against itself and earlier versions of itself (and the head start)
     on 2 to 6 handed tables and learn from what won chips (PPO). Progress is saved after every
     round, so a stopped run carries on with `--resume`. With `--hard-bot` (below) half the
     opponent seats are the backend's real Hard bots, 40% of tables are heads-up, every 10 rounds
     it plays Hard heads-up and six-handed on the same deals each time, and a version that does
     best in the weaker of the two is confirmed on 10x as many fresh hands before it is kept.
     When the kept version isn't the last, `last.onnx` is saved too.
- `holdem/onnx_export.py` saves the model as `model.onnx`, the file the backend runs.
- `scripts/export-hands.sh` exports recorded hands from Postgres. It takes practice hands from
  `bot_hands` and public-table hands from the hand history. Private tables are left out, and no
  user ids, names or emails are exported.

Models and exported hands never go in git (`.gitignore`).

## Setup

```bash
cd training
python3 -m venv .venv && . .venv/bin/activate
pip install torch --index-url https://download.pytorch.org/whl/cpu   # no GPU needed
pip install -e '.[dev,train]'
python -m pytest -q          # parity with the Java engine, recorded hands, small training runs
ruff check . && ruff format --check .
```

## Training on GitHub (the usual way)

Actions › **Train bot model** › Run workflow (`.github/workflows/train-model.yml`). It runs on
GitHub's free runners (4 CPUs, no GPU, at most 6 hours a run):

1. The first run gets its head start from bot-vs-bot hands the backend plays
   (`BotHandsExport`), since GitHub can't see your database.
2. Self-play for up to 5 hours. Where it stopped is saved to the `bot-model-training`
   pre-release; the next run carries on from there (tick "Start over" to begin again; a
   checkpoint for older features, an earlier `FEATURE_VERSION`, starts over by itself).
3. The acceptance match: 200,000 duplicate hands on the real engine against the Hard bots
   (`ModelAcceptanceTest`). Only if the model wins at least 10 big blinds per 100 hands both
   heads-up and at a six-handed table is it published, as release `bot-model-v<run>` with
   `model.onnx`, `training.json` and `acceptance.json`. Otherwise run the workflow again to train
   longer.

## Training against the Hard bots

The Hard bots aren't copied into Python: `holdem/hard_bots.py` runs the backend's own
`HardBotServer` (a test class) in a Java process per worker and sends it decisions over a pipe,
so the model trains against exactly the bots its acceptance match plays. Point `--hard-bot` (or
`HOLDEM_HARD_BOT`) at the command that starts it; the workflow does this for you:

```bash
cd backend && ./mvnw -q -pl app test-compile dependency:build-classpath \
  -Dmdep.outputFile=target/test-classpath.txt -Dmdep.includeScope=test && cd ..
export HOLDEM_HARD_BOT="java -cp $PWD/backend/app/target/test-classes:$PWD/backend/app/target/classes:$(cat backend/app/target/test-classpath.txt) com.poker.holdem.table.bots.HardBotServer"
cd training && python -m scripts.train --hands data/bot-hands.jsonl --hours 0.25   # or run the tests with it set
```

## Training on your own computer

With real recorded hands for the head start:

```bash
docker compose up -d                          # the stack, with some hands played
training/scripts/export-hands.sh 90           # last 90 days -> training/data/hands.jsonl
cd training && python -m scripts.check_hands  # how many replay, and how many decisions
python -m scripts.train --hands data/hands.jsonl --hours 2      # -> models/model.onnx
python -m scripts.train --hours 2 --resume                      # carry on later
```

Then the acceptance match (a few minutes):

```bash
cd backend && ./mvnw test -Dtest=ModelAcceptanceTest -Dsurefire.failIfNoSpecifiedTests=false \
  -Dmodel.path=../../training/models/model.onnx -Dmodel.report=../../training/models/acceptance.json
```

Tests run in `backend/app`, so relative paths start from there. It plays the Hard bots on their Rules numbers. To play your Tuned Hard numbers instead, save the
newest ones and pass them with `-Dmodel.hardParams=$PWD/hard.json`:

```bash
docker compose exec -T db psql -U holdem -d holdem -t -A \
  -c "SELECT params FROM bot_param_sets WHERE difficulty = 'HARD' ORDER BY version DESC LIMIT 1" > hard.json
```

## When the Java engine changes

`ParityFixturesTest` (backend) fails until the fixtures are made again:

```bash
cd backend && ./mvnw -pl holdem-engine test -Dtest=ParityFixturesTest -Dparity.write=true
cd ../training && python -m pytest -q      # then fix holdem/ until this passes
```

## When the features change

Change `holdem/features.py`, bump `FEATURE_VERSION`, then:

```bash
python -m scripts.write_feature_fixtures   # fixtures/features.jsonl and the tiny test model
```

and make the same change in the backend's `ModelFeatures` until `ModelFeaturesParityTest` passes.
Models trained on the old features won't load (the file says which version it reads), so train a
new one.
