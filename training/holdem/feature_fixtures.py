"""Fixtures that make the backend build exactly the same features as holdem.features.

Each line is one hand played with random legal moves on varied tables (2 to 10 seats, empty and
sitting-out seats, short stacks, antes): the commands to replay it on the Java engine, and for
every decision the features, the legal-action mask and the raise-to amount of each raise action.
The backend's ModelFeaturesParityTest replays them. tests/test_features.py checks the file is up
to date; write it again with `python -m scripts.write_feature_fixtures` after changing features.
"""

from __future__ import annotations

import json
import random
from pathlib import Path

from .cards import full_deck
from .engine import TableConfig, TableEngine
from .features import ACTIONS, FEATURE_VERSION, features, legal_mask, observe, raise_to, to_move

PATH = Path(__file__).resolve().parent.parent / "fixtures" / "features.jsonl"
SEED = 20261206
HANDS = 300


def generate(seed: int = SEED, hands: int = HANDS) -> list[dict]:
    rng = random.Random(seed)
    return [_hand(rng) for _ in range(hands)]


def _hand(rng: random.Random) -> dict:
    max_seats = 10
    small_blind = rng.choice((1, 5, 25))
    big_blind = small_blind * 2
    ante = rng.choice((0, 0, 0, small_blind // 5 or 1))
    players = rng.randint(2, 9)
    seats = sorted(rng.sample(range(max_seats), players))
    sitting_out = {s for s in seats if rng.random() < 0.08}
    if len(seats) - len(sitting_out) < 2:
        sitting_out = set()
    stacks = {s: big_blind * rng.choice((1, 3, 15, 40, 100, 100, 100, 250)) + rng.randint(0, big_blind) for s in seats}
    ready = [s for s in seats if s not in sitting_out]
    button = rng.choice(ready)
    deck = full_deck()
    rng.shuffle(deck)

    engine = TableEngine(TableConfig(small_blind, big_blind, ante, max_seats))
    for s in seats:
        engine.apply({"type": "SitDown", "playerId": f"p{s}", "name": f"P{s}", "seat": s, "stack": stacks[s]})
        if s in sitting_out:
            engine.apply({"type": "SitOut", "playerId": f"p{s}"})
    engine.apply({"type": "StartHand", "deck": [c.code for c in deck], "button": button})

    decisions = []
    while engine.hand is not None:
        pid = engine.player_to_act()
        o = observe(engine, pid)
        mask = legal_mask(o)
        action = rng.choice([a for a in range(len(ACTIONS)) if mask[a]])
        kind, amount = to_move(o, action)
        decisions.append(
            {
                "seat": o.seat,
                "features": features(o),
                "mask": mask,
                "raiseTo": [raise_to(o, a) if a >= 2 and o.can_raise else 0 for a in range(len(ACTIONS))],
                "action": kind,
                "amount": amount,
            }
        )
        engine.apply({"type": "Act", "playerId": pid, "action": kind, "amount": amount})
    return {
        "featureVersion": FEATURE_VERSION,
        "smallBlind": small_blind,
        "bigBlind": big_blind,
        "ante": ante,
        "maxSeats": max_seats,
        "seats": [{"seat": s, "stack": stacks[s], "sittingOut": s in sitting_out} for s in seats],
        "button": button,
        "deck": [c.code for c in deck],
        "decisions": decisions,
    }


def lines(hands: list[dict]) -> str:
    return "".join(json.dumps(h, separators=(",", ":")) + "\n" for h in hands)
