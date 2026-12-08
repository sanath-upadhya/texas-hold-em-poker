"""The Hard bots from the backend as training opponents.

The tests that play hands need the backend's HardBotServer: set HOLDEM_HARD_BOT to the command
that starts it (README, "Training against the Hard bots"); without it they're skipped.
"""

import os
import random

import pytest

from holdem.features import observe
from holdem.hard_bots import STYLES, request
from holdem.selfplay import BIG_BLIND, Deal, _start, duplicate_deals, training_deals

COMMAND = os.environ.get("HOLDEM_HARD_BOT")


def test_a_request_shows_the_seat_only_its_own_cards():
    deal = next(duplicate_deals(1, [0, 1, 1], random.Random(1)))
    r = _start(deal)
    o = observe(r.engine, r.engine.player_to_act())
    req = request(5, 35, o)
    assert req["id"] == 5 and req["style"] == 35
    assert req["legal"]["seat"] == o.seat
    assert req["view"]["street"] == "PRE_FLOP" and req["view"]["pot"] == BIG_BLIND * 3 // 2
    holes = {s["seat"]: s["hole"] for s in req["view"]["seats"]}
    assert len(holes[o.seat]) == 2
    assert all(h == [] for seat, h in holes.items() if seat != o.seat)


def test_training_deals_seat_hard_bots_with_the_exams_styles():
    rng = random.Random(2)
    deals = list(training_deals(2000, 2, rng, hard=3, hard_share=0.5, sizes=(2, 6)))
    seats = [b for d in deals for b in d.brains]
    assert all(0 in d.brains for d in deals)
    opponents = [b for b in seats if b != 0]
    assert 0.4 < sum(1 for b in opponents if b == 3) / len(opponents) < 0.6
    assert all(d.styles is not None and set(d.styles) <= set(STYLES) for d in deals)


def test_duplicate_deals_move_styles_with_their_brains():
    deals: list[Deal] = list(duplicate_deals(1, [0, 1, 1], random.Random(3), styles=[50, 20, 80]))
    for d in deals:
        assert d.styles[d.brains.index(0)] == 50


@pytest.mark.skipif(not COMMAND, reason="HOLDEM_HARD_BOT isn't set")
def test_hard_bots_play_whole_hands_against_a_model():
    torch = pytest.importorskip("torch")
    from holdem.hard_bots import HardBots
    from holdem.model import PolicyNet
    from holdem.selfplay import play

    torch.manual_seed(0)
    rng = random.Random(4)
    with HardBots(COMMAND, seed=1) as hard:
        # The engine refuses illegal moves, so finishing every hand is the check.
        result = play([PolicyNet(16), hard], training_deals(200, 0, rng, hard=1, sizes=(2, 3, 6)), rng, tables=16)
    assert sum(result.won) == 0
    assert result.hands[1] > 0 and result.steps
