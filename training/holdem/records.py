"""Recorded hands: reading the export (scripts/export-hands.sh) and replaying each hand on the
engine to get every decision a player made, with what they could see at the time.

One line of the export is {"source": "practice" | "table", "playedAt": ..., "hand": {...}}, where
"hand" has the shape of PracticeHandLog.StoredHand (table hands are exported in the same shape):

    smallBlind, bigBlind, ante (table hands only), button, board, seats, actions
    seats:   seat, human, difficulty, style, brain, startingStack, endingStack, cards, outcome
    actions: seat, street, type (ANTE, SMALL_BLIND, BIG_BLIND, FOLD, CHECK, CALL, BET, RAISE,
             ALL_IN, RETURNED), amount, streetTotal

Nothing in it says who a person was: seats are numbers only.
"""

from __future__ import annotations

import json
from collections.abc import Iterable, Iterator
from dataclasses import dataclass, field
from pathlib import Path

from .cards import Card, full_deck
from .engine import IllegalAction, TableConfig, TableEngine
from .features import Observation, observe

FORCED = {"ANTE", "SMALL_BLIND", "BIG_BLIND", "RETURNED"}
MAX_SEATS = 10


class ReplayError(Exception):
    """The recorded hand can't be played back on the engine (e.g. an older or damaged record)."""


@dataclass(frozen=True, slots=True)
class SeatInfo:
    seat: int
    human: bool
    difficulty: str | None  # EASY, MEDIUM, HARD for bots
    style: int | None  # 0 cautious .. 100 aggressive
    brain: str | None  # RULES, TUNED, MODEL
    starting_stack: int
    ending_stack: int
    cards: tuple[Card, ...] | None


@dataclass(frozen=True, slots=True)
class RecordedHand:
    source: str  # "practice" or "table"
    played_at: str | None
    small_blind: int
    big_blind: int
    ante: int
    button: int
    board: tuple[Card, ...]
    seats: tuple[SeatInfo, ...]
    actions: tuple[dict, ...]

    def seat(self, seat: int) -> SeatInfo:
        return next(s for s in self.seats if s.seat == seat)


@dataclass(frozen=True, slots=True)
class Decision:
    """One choice a player made, with only what they could see when they made it."""

    seat: int
    player: SeatInfo
    street: str
    hole: tuple[Card, ...] | None
    board: tuple[Card, ...]
    button: int
    big_blind: int
    pot: int  # everything put in so far, this street included
    stacks: dict[int, int]  # seat -> chips behind
    street_bets: dict[int, int]
    in_hand: tuple[int, ...]  # seats that haven't folded
    to_call: int
    can_check: bool
    can_raise: bool
    min_raise_to: int
    max_raise_to: int
    history: tuple[tuple[int, str, str, int], ...]  # (seat, street, action, street total) so far
    action: str  # FOLD, CHECK, CALL or RAISE (a bet is a raise from 0; all-ins become one of these)
    raise_to: int  # the street total after a RAISE, else 0
    observation: Observation  # the same decision as the model sees it (holdem.features)


@dataclass(slots=True)
class Replay:
    hand: RecordedHand
    decisions: list[Decision] = field(default_factory=list)
    final_stacks: dict[int, int] = field(default_factory=dict)


def parse(line: dict) -> RecordedHand:
    h = line["hand"]
    seats = []
    for s in h["seats"]:
        cs = s.get("cards")
        seats.append(
            SeatInfo(
                seat=s["seat"],
                human=bool(s.get("human")),
                difficulty=s.get("difficulty"),
                style=s.get("style"),
                brain=s.get("brain"),
                starting_stack=s["startingStack"],
                ending_stack=s["endingStack"],
                cards=tuple(Card.of(c) for c in cs) if cs else None,
            )
        )
    actions = tuple(h.get("actions") or ())
    ante = h.get("ante")
    if ante is None:
        ante = max((a["amount"] for a in actions if a["type"] == "ANTE"), default=0)
    return RecordedHand(
        source=line.get("source", "practice"),
        played_at=line.get("playedAt"),
        small_blind=h["smallBlind"],
        big_blind=h["bigBlind"],
        ante=ante,
        button=h["button"],
        board=tuple(Card.of(c) for c in h.get("board") or ()),
        seats=tuple(sorted(seats, key=lambda s: s.seat)),
        actions=actions,
    )


def read(path: str | Path) -> Iterator[RecordedHand]:
    """Every hand in an export file (JSON lines)."""
    with open(path, encoding="utf-8") as f:
        for line in f:
            if line.strip():
                yield parse(json.loads(line))


def deck_for(hand: RecordedHand) -> list[Card]:
    """A deck that deals this hand's known cards where the engine will draw them: hole cards one at
    a time from left of the button round to the button, twice, then burn + flop, burn + turn,
    burn + river. Unknown cards are filled with ones nobody holds."""
    seats = [s.seat for s in hand.seats]
    order = [s for s in seats if s > hand.button] + [s for s in seats if s <= hand.button]
    slots: list[Card | None] = [None] * 52
    i = 0
    for rnd in range(2):
        for seat in order:
            cs = hand.seat(seat).cards
            slots[i] = cs[rnd] if cs else None
            i += 1
    board = list(hand.board)
    for street_cards in (board[0:3], board[3:4], board[4:5]):
        i += 1  # burn
        for c in street_cards:
            slots[i] = c
            i += 1
    used = {c for c in slots if c is not None}
    if len(used) != sum(1 for c in slots if c is not None):
        raise ReplayError("A card appears twice")
    spare = iter(c for c in full_deck() if c not in used)
    return [c if c is not None else next(spare) for c in slots]


def replay(hand: RecordedHand) -> Replay:
    """Plays the hand back on the engine and collects every decision. Raises ReplayError if the
    record and the rules disagree (wrong player to act, an illegal move, other final stacks)."""
    if len(hand.seats) < 2 or any(s.seat >= MAX_SEATS for s in hand.seats):
        raise ReplayError("Needs 2 to 10 seats")
    engine = TableEngine(TableConfig(hand.small_blind, hand.big_blind, hand.ante, MAX_SEATS))
    ids = {}
    try:
        for s in hand.seats:
            ids[s.seat] = f"s{s.seat}"
            engine.apply(
                {
                    "type": "SitDown",
                    "playerId": ids[s.seat],
                    "name": ids[s.seat],
                    "seat": s.seat,
                    "stack": s.starting_stack,
                }
            )
        engine.apply({"type": "StartHand", "deck": deck_for(hand), "button": hand.button})
    except (IllegalAction, ValueError) as e:
        raise ReplayError(f"Can't start the hand: {e}") from e

    result = Replay(hand)
    history: list[tuple[int, str, str, int]] = []
    for a in hand.actions:
        if a["type"] in FORCED:
            continue
        seat = a["seat"]
        h = engine.hand
        if h is None or h.to_act != seat:
            raise ReplayError(f"Seat {seat} acted out of turn ({a})")
        legal = engine.legal_actions(ids[seat])
        assert legal is not None
        kind = a["type"]
        amount = int(a.get("streetTotal") or 0)
        if kind == "ALL_IN":
            hs = h.players[seat]
            total = hs.street_bet + engine.seats[seat].stack  # type: ignore[union-attr]
            action, raise_to = ("RAISE", total) if total > h.current_bet else ("CALL", 0)
        elif kind in ("BET", "RAISE"):
            action, raise_to = "RAISE", amount
        else:
            action, raise_to = kind, 0
        street = h.street
        total = a.get("streetTotal")
        if total is None:
            total = h.players[seat].street_bet
        result.decisions.append(_decision(engine, hand, seat, legal, history, action, raise_to))
        try:
            engine.apply({"type": "Act", "playerId": ids[seat], "action": kind, "amount": amount})
        except IllegalAction as e:
            raise ReplayError(f"Seat {seat} {kind} {amount} isn't legal: {e}") from e
        history.append((seat, street, action, int(total)))
    if engine.hand is not None:
        raise ReplayError("The record ends before the hand does")
    result.final_stacks = {s.seat: engine.seats[s.seat].stack for s in hand.seats}  # type: ignore[union-attr]
    want = {s.seat: s.ending_stack for s in hand.seats}
    if result.final_stacks != want:
        raise ReplayError(f"Final stacks {result.final_stacks} but the record says {want}")
    return result


def _decision(
    engine: TableEngine, hand: RecordedHand, seat: int, legal, history, action: str, raise_to: int
) -> Decision:
    h = engine.hand
    assert h is not None
    return Decision(
        seat=seat,
        player=hand.seat(seat),
        street=h.street,
        hole=tuple(h.players[seat].hole),
        board=tuple(h.board),
        button=engine.button_seat,
        big_blind=hand.big_blind,
        pot=sum(p.committed for p in h.players.values()),
        stacks={s: engine.seats[s].stack for s in h.order},  # type: ignore[union-attr]
        street_bets={s: p.street_bet for s, p in h.players.items()},
        in_hand=tuple(s for s, p in sorted(h.players.items()) if p.status != "FOLDED"),
        to_call=legal.call_amount,
        can_check=legal.can_check,
        can_raise=legal.can_raise,
        min_raise_to=legal.min_raise_to,
        max_raise_to=legal.max_raise_to,
        history=tuple(history),
        action=action,
        raise_to=raise_to,
        observation=observe(engine, engine.seats[seat].player_id),  # type: ignore[union-attr]
    )


@dataclass(slots=True)
class Summary:
    hands: int = 0
    replayed: int = 0
    decisions: int = 0
    human_decisions: int = 0
    skipped: dict[str, int] = field(default_factory=dict)


def replay_all(hands: Iterable[RecordedHand]) -> tuple[list[Replay], Summary]:
    """Replays every hand it can; the rest are counted by reason in the summary."""
    out: list[Replay] = []
    summary = Summary()
    for hand in hands:
        summary.hands += 1
        try:
            r = replay(hand)
        except ReplayError as e:
            reason = str(e).split(":")[0].split("(")[0].strip()
            summary.skipped[reason] = summary.skipped.get(reason, 0) + 1
            continue
        out.append(r)
        summary.replayed += 1
        summary.decisions += len(r.decisions)
        summary.human_decisions += sum(1 for d in r.decisions if d.player.human)
    return out, summary
