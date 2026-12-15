# Bots and the trained model

Bots only play at **practice tables**. They go through the same engine and rules as people: a bot is a seat whose decisions come from a policy instead of a browser, submitted after a short think time (1.2 s).

Each difficulty (Easy, Medium, Hard) has a **brain** that an admin picks in Admin › Bots:

| Brain | What the bots play |
|---|---|
| **Rules** | The hand-written strategy with its shipped numbers |
| **Tuned** | The same strategy with the newest numbers from nightly tuning (the shipped numbers until the first tuning run keeps a change) |
| **Model** | A neural network trained by self-play, downloaded from a GitHub Release |

The defaults, until an admin picks one, are Easy on Rules and Medium and Hard on Tuned (`app.bot-learning.brains`).

```mermaid
flowchart LR
    hands["Practice and public hands"] -->|"nightly, 4 AM UTC"| tuner["BotTuner"]
    tuner -->|"new version if it helps"| params[("bot_param_sets")]
    params --> tuned["Tuned brain"]
    hands -->|"export (no user ids)"| train["training/ (Python)"]
    selfplay["Self-play vs itself and Hard bots"] --> train
    train -->|"passes the acceptance match"| release["GitHub Release bot-model-vN"]
    release -->|"every 6 h"| model["Model brain"]
```

## The rules bots

- **Easy** (`SimpleBotPolicy`): plain hand-strength rules.
- **Medium and Hard** (`table/bots/SmartBotPolicy`): Monte Carlo equity (`Equity`, with a fast `HandScore`) weighed against pot odds. Hard also reads ranges (what starting hands an opponent plays, and after the flop what a bettor or caller likely holds on this board; small bets count for less than big ones, a raise over Hard's own bet for more, and it remembers who raised before the flop or bet an earlier street), position and initiative, and uses traps, continuation bets, semi-bluffs and bet sizing.
- Each bot also has a **style** from 0 (cautious) to 100 (aggressive), picked when the practice table is set up.
- Every number they decide with (thresholds, rates, bet sizes) is a `BotParam` with a safe range, for example `OPEN_SIZE` (opening raise, 2–4 big blinds) or `BLUFF_RATE` (2–25%). A set of them is a `BotParams` version; version 0 is the Rules numbers. A bot reads its numbers once per hand.
- `BotStrengthSimulationTest` plays duplicate bot-vs-bot matches on the real engine and checks Hard > Medium > Easy. Rerun it after changing a bot.
- Hard's reading of opponents' hands is `RangeReader`, shared with the practice **coach** (`Coach`): on the person's turn it estimates their equity (2,500 deals, a seed fixed per decision so the number doesn't move) against the bots' likely ranges and suggests Hard's move on its Rules numbers at a balanced style, without bluffs or traps; after the move `Coach.grade` compares it (good, could be better, costly; costly = giving up at least 2 big blinds and 20% of the pot on average). `CoachSimulationTest` checks hints stay quick (about 1 ms), that always following them holds its own against Hard and beats Medium and Easy, and that Easy's moves are graded costly more often than Hard's.

## What the bots learn from

- Every finished practice hand is saved to `bot_hands` as JSON, with the person's seat marked `human` and no user id, written in batches every 5 s and deleted after 90 days. A separate copy with the player's id goes to `practice_hand_history` for the Coach (`coach/PracticeHandHistory`); the bots never read it.
- Public-table hands come from the hand history. Private-table hands are never used.
- `PlayerProfile` sums up how people play (how often they put chips in before the flop, raise before the flop, bet when checked to, fold to a bet, and raise a bet). With fewer than 200 player-hands it uses a typical casual player instead.

## Nightly tuning

`NightlyTuning` runs at 4 AM UTC on one backend (the `bot-tuner` role in `cluster_roles`). For each difficulty on the Tuned brain:

1. `HandStats` reads the last 7 days of hands. A difficulty's result is how many big blinds per 100 hands people won in practice hands where every bot was that difficulty. Fewer than 500 hands against people: skipped.
2. `BotTuner` builds 16 candidate settings near today's numbers: 1–3 numbers moved by at most 10% of their value, never out of their safe range.
3. Each candidate plays 5,000 duplicate deals (`BotMatch`) against `PersonPolicy`, a player that plays like the profile of real people.
4. The best candidate is checked on 10,000 fresh deals (`SanityWatch`) and for Hard > Medium > Easy (1,500 deals per pair).
5. It is kept, as a new version in `bot_param_sets`, only if it moves the difficulty toward its goal (`TuningGoal`) and beats today's numbers on the fresh deals by at least `min-gain` (1 bb/100):

   | Difficulty | Goal |
   |---|---|
   | Easy | People win 10–30 bb/100 |
   | Medium | People roughly break even (−3 to +3 bb/100) |
   | Hard | Win as much as possible |

Every difficulty's outcome, kept or not, goes to `bot_tuning_runs`. Admins can also run tuning now, pause it, see each difficulty's version history and roll back (which makes a new version with the older numbers). One run at a time across all backends (`bot_tuning_state.running_since`; a run older than an hour counts as dead).

## The trained model

The code is in `training/` (Python) and `backend/app/.../table/bots/model/` (Java). `training/README.md` has every command.

### A copy of the rules in Python

`training/holdem/` re-implements `TableEngine` and `HandEvaluator` so training can play millions of hands without the backend. It must behave exactly like the Java engine: the backend's `ParityFixturesTest` records real engine runs into `training/fixtures/*.jsonl`, and the Python tests replay them and compare every event. When the Java engine changes, that test fails until the fixtures are regenerated (`-Dparity.write=true`) and the Python copy is fixed.

### What the model sees and does

- **Inputs:** 54 numbers from the player's own view (`holdem/features.py`, `FEATURE_VERSION` 2): the hole cards, the best made hand and draws, the board's texture, the street, the betting in pot and stack terms (pot odds, stack-to-pot, bet sizes), the other players (how many are in, all-in, still to act, position), and since version 2 how the hand has gone (raises before the flop and who made the last one, whether the flop and turn were bet and by whom, bets this street, where the pot came from, and who bet or raised last and whether they act after). The history comes from `TableView.history` (per street: bets and raises, chips put in, last bettor), which only the bots read.
- **Feature versions:** a model only runs on servers built for its feature version (`BotModel` refuses others). The workflow writes "Feature version: N" in the release notes, and servers only download releases for their own version (`GitHubModelReleases`; notes without it are version 1).
- **Outputs:** a score for each of 7 actions (fold, check/call, raise minimum, raise half the pot, raise the pot, raise two pots, all-in) and an estimate of what the hand is worth. Illegal actions are masked out.
- **Network:** a small MLP (two layers of 256). It picks among the legal actions at random in proportion to the scores (softmax), so it mixes its play.
- The backend builds the same 54 numbers in `ModelFeatures`; `ModelFeaturesParityTest` checks them against `fixtures/features.jsonl`.

### Training

`python -m scripts.train` (`holdem/train.py`) works in two stages:

1. **Head start (imitation).** The model copies the moves in recorded hands, so it starts out playing roughly like the bots and people instead of at random. Hard bots' and people's moves count fully, Medium half, Easy a fifth. On GitHub there is no database, so the head start uses bot-vs-bot hands the backend plays (`BotHandsExport`, 50,000 by default).
2. **Self-play with PPO.** Rounds of 20,000 hands on 2 to 6-handed tables against the current model, a pool of 8 earlier versions and, with `--hard-bot`, the backend's real Hard bots in half the opponent seats (40% of tables heads-up). After each round the model is nudged toward the moves that won chips (PPO: learning rate 3e-4, clip 0.2, 4 epochs, entropy bonus 0.01). Every 10 rounds it plays Hard heads-up and six-handed, on the same deals each time so versions are compared fairly. A version that beats the best so far in the weaker of the two is checked again on 10 times as many fresh deals (`confirm_scale`) and kept only if it still wins there, so one lucky check can't pick it. When the kept version isn't the last one, the last is saved as `last.onnx` too.

The Hard bots aren't copied into Python: `holdem/hard_bots.py` starts the backend's `HardBotServer` (a test class) in one Java process per worker and sends it decisions as JSON lines, so training plays exactly the bots the acceptance match plays.

Progress is checkpointed after every round, so a stopped run carries on with `--resume`. A checkpoint from before the model's inputs changed (`FEATURE_VERSION`) can't be resumed: `--resume` refuses it, and the workflow starts over with a fresh head start instead.

### Export and acceptance

- `holdem/onnx_export.py` saves the model as `model.onnx`, which records the feature version it reads.
- **Acceptance match** (`ModelAcceptanceTest`): 200,000 duplicate hands on the real Java engine against the Hard bots, half heads-up and half six-handed. Duplicate means each deal is replayed once per seating, so the cards even out and only the decisions differ. The model must win **at least 10 big blinds per 100 hands in both**, or it isn't published. When training saved `last.onnx`, the workflow plays the acceptance match with both and publishes the one with the better weaker result.

### The Train bot model workflow

Actions › **Train bot model** › Run workflow (`.github/workflows/train-model.yml`), on GitHub's free runners (4 CPUs, no GPU, 6 hours at most per job).

| Input | Default | Meaning |
|---|---|---|
| `hours` | 5 | Hours of self-play (at most 5) |
| `fresh` | off | Start over instead of carrying on from the last run's checkpoint |
| `bot_hands` | 50000 | Bot-vs-bot hands for the head start, when starting over |

Steps: build the Hard bots, fetch the last checkpoint from the `bot-model-training` pre-release (or play bot-vs-bot hands for a head start), train, save the checkpoint back to that pre-release, run the acceptance match, and only if it passes publish release `bot-model-v<run number>` with `model.onnx`, `training.json` and `acceptance.json`. A run that fails acceptance can simply be run again to train longer.

### Using the model in the app

- `BotModels` on each backend loads the newest model in its `bot-models` directory at startup, then every 6 hours asks GitHub for the latest `bot-model-v*` release of the public repository (no token), downloads `model.onnx` into the shared `bot-models` Docker volume (keeping two), and swaps it in. `BotModel` refuses a model with a different feature version.
- `ModelBotPolicy`: with the Model brain and a model loaded, every practice bot plays the model for the hand. **Hard** plays it as trained; **Medium** and **Easy** play a weaker version on purpose (flatter choices, and plain mistakes 8% and 20% of the time).
- Any decision that throws, or takes longer than 50 ms, plays the rules bot's move with the Tuned numbers instead, and counts as a fallback.
- Each backend writes its model status to `bot_model_nodes` every minute (model version, last error, fallbacks in the last 24 hours). Admin › Bots shows it and warns about a running backend without the newest model. Model can only be picked once a running backend has a model.

### Training on your own computer

```bash
cd training
python3 -m venv .venv && . .venv/bin/activate
pip install torch --index-url https://download.pytorch.org/whl/cpu
pip install -e '.[dev,train]'
docker compose up -d && training/scripts/export-hands.sh 90     # real hands for the head start (from the repo root)
python -m scripts.check_hands                                    # how many replay
python -m scripts.train --hands data/hands.jsonl --hours 2       # -> models/model.onnx
```

Then run the acceptance match from `backend/` with `-Dmodel.path=../../training/models/model.onnx` (tests run in `backend/app`). Models and exported hands are never committed.

### Status

The first run (6 December 2026) trained without facing the Hard bots and failed acceptance (−59 bb/100 heads-up, +20 six-handed), so no model was published. Training against the real Hard bots was added in PR 76 (and the bar raised to +10 bb/100); the second run, from scratch on 8 December, passed with +97.5 bb/100 heads-up and +130.3 six-handed and is published as `bot-model-v2` (feature version 1). The hand-history inputs (feature version 2) came next: servers built with them don't load `bot-model-v2`, so until a version 2 model passes, Model bots play Tuned.
