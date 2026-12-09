"""Trains the bots' model and saves it as ONNX with a report.

python -m scripts.train [--hands data/hands.jsonl ...] [--hours 5] [--workers 4] [--resume]
                        [--hard-bot "java -cp ... com.poker.holdem.table.bots.HardBotServer"]

With --hard-bot (or HOLDEM_HARD_BOT) the model also trains against the backend's real Hard bots
and the version that did best against them is the one saved (see README).

Writes models/checkpoint.pt (progress; --resume carries on from it), models/model.onnx and
models/training.json (settings, results per round, how the head start went). The model still has
to pass the acceptance match against the Hard bots in the backend before anyone uses it
(see README).
"""

from __future__ import annotations

import argparse
import json
import os
import sys
import time
from dataclasses import asdict
from pathlib import Path

from holdem.features import FEATURE_VERSION
from holdem.onnx_export import check, export
from holdem.records import read, replay_all
from holdem.train import Config, last_net, train

MODELS = Path(__file__).resolve().parent.parent / "models"


def main(argv: list[str]) -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--hands", nargs="*", default=[], help="recorded hands (JSON lines) for the head start")
    p.add_argument("--hours", type=float, default=Config.hours)
    p.add_argument("--rounds", type=int, default=None, help="stop after this many rounds in all")
    p.add_argument("--hands-per-round", type=int, default=Config.hands_per_round)
    p.add_argument("--workers", type=int, default=Config.workers)
    p.add_argument("--seed", type=int, default=Config.seed)
    p.add_argument("--resume", action="store_true", help="carry on from the checkpoint")
    p.add_argument(
        "--hard-bot",
        default=os.environ.get("HOLDEM_HARD_BOT") or None,
        help="command that starts the backend's HardBotServer (train against the Hard bots too)",
    )
    p.add_argument("--out", type=Path, default=MODELS)
    args = p.parse_args(argv)

    cfg = Config(
        hours=args.hours,
        hands_per_round=args.hands_per_round,
        workers=args.workers,
        seed=args.seed,
        max_rounds=args.rounds,
        hard_bot=args.hard_bot,
    )
    replays = []
    for path in args.hands:
        rs, summary = replay_all(read(path))
        print(f"{path}: {summary.replayed} of {summary.hands} hands replayed, {summary.decisions:,} decisions")
        replays.extend(rs)

    started = time.time()
    checkpoint = args.out / "checkpoint.pt"
    net, state = train(cfg, checkpoint, replays, resume=args.resume)

    onnx_path = args.out / "model.onnx"
    export(net, onnx_path, {"rounds": str(state.rounds), "hands": str(state.hands)})
    diff = check(net, onnx_path)
    if diff > 1e-4:
        print(f"ONNX output differs from PyTorch by {diff}", file=sys.stderr)
        return 1
    # When an earlier version was kept, also save the last one: the workflow gives both the
    # acceptance match and publishes the better.
    last_path = args.out / "last.onnx"
    last_path.unlink(missing_ok=True)
    if state.best is not None and state.best["round"] != state.rounds:
        last = last_net(checkpoint)
        export(last, last_path, {"rounds": str(state.rounds), "hands": str(state.hands)})
        if check(last, last_path) > 1e-4:
            print("ONNX output of the last version differs from PyTorch", file=sys.stderr)
            return 1
    report = {
        "featureVersion": FEATURE_VERSION,
        "config": asdict(cfg),
        "rounds": state.rounds,
        "hands": state.hands,
        "trainingSeconds": round(state.seconds),
        "thisRunSeconds": round(time.time() - started),
        "recordedHands": len(replays),
        "kept": state.best,
        "history": state.history,
    }
    (args.out / "training.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    print(f"Saved {onnx_path} after {state.rounds} rounds, {state.hands:,} self-play hands")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
