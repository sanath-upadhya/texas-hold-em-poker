"""The Python evaluator scores every fixture hand exactly like engine/HandEvaluator.java."""

import pytest

from holdem.cards import cards
from holdem.evaluator import HandRank, evaluate

from .conftest import read_lines

HANDS = read_lines("evaluator.jsonl")


def test_fixtures_cover_every_category():
    assert {h["hand"]["rank"] for h in HANDS} == {r.name for r in HandRank}


def test_every_hand_matches_java():
    mismatches = []
    for h in HANDS:
        got = evaluate(cards(h["cards"])).to_json()
        if got != h["hand"]:
            mismatches.append((h["cards"], h["hand"], got))
    assert not mismatches, f"{len(mismatches)} differ, first: {mismatches[0]}"


def test_comparisons_follow_category_then_tiebreakers():
    wheel = evaluate(cards("As2d3c4h5s9d"))
    six_high = evaluate(cards("2d3c4h5s6sKd"))
    assert wheel.rank == HandRank.STRAIGHT and wheel.tiebreakers == (3,)
    assert six_high.beats(wheel)
    assert evaluate(cards("AsAdKcKh2s")).ties(evaluate(cards("AcAhKdKs2d")))


@pytest.mark.parametrize("bad", ["AsKd", "AsKdQcJhTs9d8c7h", "AsAsKdQcJh"])
def test_refuses_bad_input(bad):
    with pytest.raises(ValueError):
        evaluate(cards(bad))
