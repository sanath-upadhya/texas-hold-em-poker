"""Recorded hands (exported by scripts/export-hands.sh) replay on the engine. The sample is real
output of the export: practice and public-table hands played through the backend API."""

import dataclasses
import json
from pathlib import Path

import pytest

from holdem.records import ReplayError, parse, read, replay, replay_all

SAMPLE = Path(__file__).resolve().parent / "data" / "sample-hands.jsonl"


def test_every_sample_hand_replays_to_its_recorded_stacks():
    hands = list(read(SAMPLE))
    replays, summary = replay_all(hands)
    assert summary.skipped == {}
    assert {r.hand.source for r in replays} == {"practice", "table"}
    assert summary.decisions > 0 and summary.human_decisions > 0


def test_decisions_are_what_the_player_could_do_and_did():
    for r in (replay(h) for h in read(SAMPLE)):
        for d in r.decisions:
            assert d.hole is not None and len(d.hole) == 2
            assert len(d.board) == {"PRE_FLOP": 0, "FLOP": 3, "TURN": 4, "RIVER": 5}[d.street]
            if d.action == "CHECK":
                assert d.can_check
            if d.action == "CALL":
                assert d.to_call > 0
            if d.action == "RAISE":
                assert d.can_raise and d.min_raise_to <= d.raise_to <= d.max_raise_to
            assert d.seat in d.in_hand


def test_bot_seats_keep_their_setup():
    practice = next(h for h in read(SAMPLE) if h.source == "practice")
    bots = [s for s in practice.seats if not s.human]
    assert bots and all(s.difficulty in ("EASY", "MEDIUM", "HARD") and s.brain for s in bots)
    assert sum(1 for s in practice.seats if s.human) == 1


def test_a_record_that_disagrees_with_the_rules_is_refused():
    hand = next(read(SAMPLE))
    first = hand.seats[0]
    wrong = dataclasses.replace(
        hand, seats=(dataclasses.replace(first, ending_stack=first.ending_stack + 1), *hand.seats[1:])
    )
    with pytest.raises(ReplayError, match="Final stacks"):
        replay(wrong)
    out_of_turn = dataclasses.replace(
        hand,
        actions=tuple(
            {**a, "seat": (a["seat"] + 1) % 10} if a["type"] not in ("ANTE", "SMALL_BLIND", "BIG_BLIND") else a
            for a in hand.actions
        ),
    )
    with pytest.raises(ReplayError):
        replay(out_of_turn)


def test_parses_an_export_line_without_an_ante():
    line = json.loads(SAMPLE.read_text().splitlines()[0])
    assert parse(line).ante == 0
