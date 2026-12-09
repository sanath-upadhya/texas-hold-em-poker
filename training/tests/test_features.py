import json

import pytest

from holdem.engine import TableConfig, TableEngine
from holdem.feature_fixtures import PATH, generate, lines
from holdem.features import (
    ACTIONS,
    ALL_IN_ACTION,
    CHECK_CALL,
    FEATURE_NAMES,
    FEATURES,
    FOLD,
    RAISE_MIN,
    RAISE_POT,
    action_for,
    features,
    legal_mask,
    observe,
    raise_to,
    to_move,
)
from holdem.records import read, replay_all
from tests.test_records import SAMPLE


def test_the_fixtures_for_the_backend_are_up_to_date():
    # If this fails after changing holdem/features.py: python -m scripts.write_feature_fixtures,
    # then make the same change in the backend's ModelFeatures.
    assert PATH.read_text(encoding="utf-8") == lines(generate())


def test_every_feature_is_named_and_between_0_and_1():
    assert len(FEATURE_NAMES) == FEATURES == len(set(FEATURE_NAMES))
    for hand in generate(seed=5, hands=100):
        for d in hand["decisions"]:
            assert len(d["features"]) == FEATURES
            assert all(0.0 <= v <= 1.0 for v in d["features"]), d["features"]


def _table(stacks, deck):
    e = TableEngine(TableConfig(5, 10, 0, 6))
    for seat, stack in enumerate(stacks):
        e.apply({"type": "SitDown", "playerId": f"p{seat}", "name": f"P{seat}", "seat": seat, "stack": stack})
    e.apply({"type": "StartHand", "deck": deck, "button": 0})
    return e


# Heads-up the button (seat 0) posts the small blind and acts first before the flop. Cards go
# out one at a time from the seat after the button: seat 0 gets Kd and Kc.
DECK = ["As", "Kd", "Ah", "Kc", "Qs", "Js", "Ts", "2d", "3c"] + [
    c for c in (r + s for s in "cdhs" for r in "23456789TJQKA") if c not in "As Kd Ah Kc Qs Js Ts 2d 3c".split()
]


def test_what_the_button_sees_before_the_flop():
    e = _table([1000, 1000], DECK)
    o = observe(e, "p0")
    f = dict(zip(FEATURE_NAMES, features(o), strict=True))
    assert [c.code for c in o.hole] == ["Kd", "Kc"]
    assert f["pocket_pair"] == 1 and f["high_rank"] == 11 / 12 and f["street_pre_flop"] == 1
    assert f["pot_odds"] == pytest.approx(5 / 20)  # 5 to call into 15
    assert f["on_button"] == 1 and f["can_raise"] == 1 and f["can_check"] == 0
    assert legal_mask(o) == [True] * len(ACTIONS)


def test_raise_sizes_are_shares_of_the_pot_after_calling():
    e = _table([1000, 1000], DECK)
    o = observe(e, "p0")
    assert raise_to(o, RAISE_MIN) == 20
    assert raise_to(o, RAISE_POT) == 10 + 20  # the current bet plus the pot after calling (15 + 5)
    assert raise_to(o, ALL_IN_ACTION) == 1000
    assert to_move(o, RAISE_POT) == ("RAISE", 30)
    assert to_move(o, CHECK_CALL) == ("CALL", 0)


def test_raises_never_go_past_all_in():
    e = _table([25, 1000], DECK)
    o = observe(e, "p0")
    # 20 behind after the small blind: a pot-sized raise (to 30) is capped at all in (25).
    assert o.max_raise_to == 25
    assert {raise_to(o, a) for a in range(RAISE_MIN, len(ACTIONS))} == {20, 25}


def test_folding_is_not_an_option_when_checking_is_free():
    e = _table([1000, 1000], DECK)
    e.apply({"type": "Act", "playerId": "p0", "action": "CALL", "amount": 0})
    o = observe(e, "p1")
    assert o.can_check
    assert legal_mask(o)[FOLD] is False
    assert action_for(o, "FOLD", 0) == CHECK_CALL


def test_recorded_moves_map_to_the_nearest_action():
    replays, _ = replay_all(read(SAMPLE))
    seen = set()
    for r in replays:
        for d in r.decisions:
            a = action_for(d.observation, d.action, d.raise_to)
            assert legal_mask(d.observation)[a]
            seen.add(a)
            if d.action == "RAISE" and a not in (ALL_IN_ACTION,):
                # The chosen size is the closest of the sizes on offer.
                got = abs(raise_to(d.observation, a) - d.raise_to)
                assert all(got <= abs(raise_to(d.observation, b) - d.raise_to) for b in range(RAISE_MIN, ALL_IN_ACTION))
    assert {FOLD, CHECK_CALL} <= seen


def test_features_dont_depend_on_the_big_blind():
    # The same spot with every amount doubled looks the same (only hole cards and ratios count).
    a = _table([1000, 1000], DECK)
    b = TableEngine(TableConfig(10, 20, 0, 6))
    for seat in range(2):
        b.apply({"type": "SitDown", "playerId": f"p{seat}", "name": "x", "seat": seat, "stack": 2000})
    b.apply({"type": "StartHand", "deck": DECK, "button": 0})
    assert features(observe(a, "p0")) == features(observe(b, "p0"))


def test_fixture_lines_are_compact_json():
    first = PATH.read_text(encoding="utf-8").splitlines()[0]
    hand = json.loads(first)
    assert {"deck", "seats", "button", "decisions"} <= hand.keys()


def test_the_hand_so_far_shows_who_has_the_lead():
    # Heads-up: the button (seat 0) raises to 30, the big blind calls; the big blind checks the
    # flop, the button bets 40 and is called. On the turn the big blind is first to act.
    e = _table([1000, 1000], DECK)
    e.apply({"type": "Act", "playerId": "p0", "action": "RAISE", "amount": 30})
    e.apply({"type": "Act", "playerId": "p1", "action": "CALL", "amount": 0})
    e.apply({"type": "Act", "playerId": "p1", "action": "CHECK", "amount": 0})
    e.apply({"type": "Act", "playerId": "p0", "action": "BET", "amount": 40})
    e.apply({"type": "Act", "playerId": "p1", "action": "CALL", "amount": 0})
    o = observe(e, "p1")
    assert o.street == "TURN"
    f = dict(zip(FEATURE_NAMES, features(o), strict=True))
    assert f["preflop_raises"] == 0.25 and f["i_raised_last_preflop"] == 0 and f["preflop_raiser_in_hand"] == 1
    assert f["flop_bet"] == 1 and f["i_bet_flop_last"] == 0 and f["turn_bet"] == 0
    assert f["raises_this_street"] == 0
    assert f["preflop_share"] == pytest.approx(60 / 140) and f["flop_share"] == pytest.approx(80 / 140)
    # The button bet last and acts after the big blind after the flop.
    assert f["aggressor_acts_after_me"] == 1 and f["i_am_last_aggressor"] == 0

    mine = dict(zip(FEATURE_NAMES, features(observe(e, "p1")), strict=True))
    e.apply({"type": "Act", "playerId": "p1", "action": "BET", "amount": 70})
    seen_by_button = dict(zip(FEATURE_NAMES, features(observe(e, "p0")), strict=True))
    assert mine["i_am_last_aggressor"] == 0
    assert seen_by_button["i_raised_last_preflop"] == 1 and seen_by_button["i_bet_flop_last"] == 1
    assert seen_by_button["raises_this_street"] == 0.25 and seen_by_button["i_am_last_aggressor"] == 0
