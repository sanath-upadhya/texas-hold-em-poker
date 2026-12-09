"""Says whether a checkpoint can be resumed with this code: exit 0 if it can, 1 if it was trained
on other features (FEATURE_VERSION changed since), so the run has to start over.

python -m scripts.checkpoint_usable models/checkpoint.pt
"""

from __future__ import annotations

import sys
from pathlib import Path

from holdem.features import FEATURE_VERSION
from holdem.train import checkpoint_feature_version


def main(argv: list[str]) -> int:
    saved = checkpoint_feature_version(Path(argv[0]))
    if saved != FEATURE_VERSION:
        print(f"The checkpoint is for feature version {saved}, this code uses {FEATURE_VERSION}")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
