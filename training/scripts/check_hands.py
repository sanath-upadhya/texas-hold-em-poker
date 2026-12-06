"""Replays an export on the engine and says how many hands and decisions it can use.

python -m scripts.check_hands [training/data/hands.jsonl]
"""

import sys
from collections import Counter
from pathlib import Path

from holdem.records import read, replay_all


def main(argv: list[str]) -> int:
    path = Path(argv[1]) if len(argv) > 1 else Path(__file__).resolve().parent.parent / "data" / "hands.jsonl"
    hands = list(read(path))
    replays, summary = replay_all(hands)
    by_source = Counter(r.hand.source for r in replays)
    print(
        f"{summary.hands} hands, {summary.replayed} replayed ({dict(by_source)}), "
        f"{summary.decisions} decisions ({summary.human_decisions} by people)"
    )
    for reason, n in sorted(summary.skipped.items()):
        print(f"  skipped {n}: {reason}")
    return 0 if summary.replayed == summary.hands else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv))
