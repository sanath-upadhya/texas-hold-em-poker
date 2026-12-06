# Training environment for the bots' model

Python code for teaching the practice bots a strategy by playing ("Model" in Admin › Bots). This
folder has the groundwork:

- `holdem/` is a copy of the game rules (`engine/TableEngine.java`, `engine/HandEvaluator.java`)
  for training to play millions of hands without the backend. It has to behave exactly like the
  Java engine. `tests/` replays fixtures made by the real engine and checks every event matches.
- `holdem/records.py` reads recorded hands, replays each one on the engine, and lists every
  decision a player made along with what they could see at the time.
- `scripts/export-hands.sh` exports recorded hands from Postgres. It takes practice hands from
  `bot_hands` and public-table hands from the hand history. Private tables are left out, and no
  user ids, names or emails are exported.

Training itself comes in the next step. Models and exported hands never go in git (`.gitignore`).

## Setup

```bash
cd training
python3 -m venv .venv && . .venv/bin/activate
pip install -e '.[dev]'
python -m pytest -q          # parity with the Java engine + recorded hands
ruff check . && ruff format --check .
```

## Recorded hands

```bash
docker compose up -d                       # the stack, with some hands played
training/scripts/export-hands.sh 90        # last 90 days -> training/data/hands.jsonl
cd training && python -m scripts.check_hands   # how many replay, and how many decisions
```

Every exported hand should replay. If one doesn't, the record and the rules disagree, so look at
the reason it gives.

## When the Java engine changes

`ParityFixturesTest` (backend) fails until the fixtures are made again:

```bash
cd backend && ./mvnw test -Dtest=ParityFixturesTest -Dparity.write=true
cd ../training && python -m pytest -q      # then fix holdem/ until this passes
```
