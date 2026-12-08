"""Playing many hands at once on the Python engine, with models in the seats.

Hands are played side by side (`tables` at a time) so each model decides for a whole batch of
seats in one go, which is what makes millions of hands affordable on a CPU.

A Deal says who sits where, with which cards and stacks. play() plays a list of deals and returns
every decision the recorded model made with how many big blinds its seat won in that hand, plus
each model's total result. A brain is a model or the backend's Hard bots (holdem.hard_bots).
"""

from __future__ import annotations

import itertools
import random
from collections.abc import Iterable, Iterator, Sequence
from dataclasses import dataclass, field

from .cards import Card, full_deck
from .engine import TableConfig, TableEngine
from .features import features, legal_mask, observe, to_move
from .hard_bots import STYLES, HardBots
from .model import PolicyNet, choose

BIG_BLIND = 10
SMALL_BLIND = 5


@dataclass(frozen=True, slots=True)
class Deal:
    deck: tuple[Card, ...]
    brains: tuple[int, ...]  # the model in each seat 0..n-1 (index into play()'s brains)
    stacks: tuple[int, ...]
    button: int = 0
    styles: tuple[int, ...] | None = None  # each seat's style, for the Hard bots (else 50)


@dataclass(slots=True)
class Step:
    features: list[float]
    mask: list[bool]
    action: int
    logp: float
    value: float
    ret: float = 0.0  # big blinds the seat won in the hand


@dataclass(slots=True)
class Result:
    steps: list[Step] = field(default_factory=list)
    won: list[int] = field(default_factory=list)  # chips won per brain
    hands: list[int] = field(default_factory=list)  # hands played per brain (seats, really)
    decisions: int = 0

    def bb_per_100(self, brain: int) -> float:
        return self.won[brain] / BIG_BLIND * 100 / max(self.hands[brain], 1)


@dataclass(slots=True)
class _Running:
    engine: TableEngine
    deal: Deal
    steps: dict[int, list[Step]]  # seat -> recorded steps
    uid: int = 0  # names this hand's Hard bots


_hand_ids = itertools.count(1)


def _start(deal: Deal) -> _Running:
    engine = TableEngine(TableConfig(SMALL_BLIND, BIG_BLIND, 0, len(deal.brains)))
    for seat, stack in enumerate(deal.stacks):
        engine.apply({"type": "SitDown", "playerId": f"p{seat}", "name": f"P{seat}", "seat": seat, "stack": stack})
    engine.apply({"type": "StartHand", "deck": list(deal.deck), "button": deal.button})
    return _Running(engine, deal, {}, next(_hand_ids))


def play(
    brains: Sequence[PolicyNet | HardBots],
    deals: Iterable[Deal],
    rng: random.Random,
    record: int | None = 0,
    tables: int = 64,
) -> Result:
    """Plays every deal. Decisions by brains[record] are kept (with log-probabilities and value
    guesses for training); record=None keeps none."""
    result = Result(won=[0] * len(brains), hands=[0] * len(brains))
    todo: Iterator[Deal] = iter(deals)
    running: list[_Running] = []

    def refill() -> None:
        while len(running) < tables:
            deal = next(todo, None)
            if deal is None:
                return
            r = _start(deal)
            if r.engine.hand is None:  # everyone all in from the blinds: already over
                _finish(r, result, record)
            else:
                running.append(r)

    refill()
    while running:
        by_brain: dict[int, list[tuple[_Running, int, object]]] = {}
        for r in running:
            pid = r.engine.player_to_act()
            seat = r.engine.seat_of(pid)
            by_brain.setdefault(r.deal.brains[seat], []).append((r, seat, observe(r.engine, pid)))
        for brain, waiting in by_brain.items():
            if isinstance(brains[brain], HardBots):
                requests = [(r.uid * 16 + seat, _style(r.deal, seat), o) for r, seat, o in waiting]
                for (r, seat, _), (kind, amount) in zip(waiting, brains[brain].decide(requests), strict=True):
                    r.engine.apply({"type": "Act", "playerId": f"p{seat}", "action": kind, "amount": amount})
                    result.decisions += 1
                continue
            observations = [o for _, _, o in waiting]
            picks = choose(brains[brain], observations, rng)
            for (r, seat, o), (action, logp, value) in zip(waiting, picks, strict=True):
                if brain == record:
                    r.steps.setdefault(seat, []).append(Step(features(o), legal_mask(o), action, logp, value))
                kind, amount = to_move(o, action)
                r.engine.apply({"type": "Act", "playerId": f"p{seat}", "action": kind, "amount": amount})
                result.decisions += 1
        still = []
        for r in running:
            if r.engine.hand is None:
                _finish(r, result, record)
            else:
                still.append(r)
        running[:] = still
        refill()
    return result


def _style(deal: Deal, seat: int) -> int:
    return deal.styles[seat] if deal.styles else 50


def _finish(r: _Running, result: Result, record: int | None) -> None:
    for seat, brain in enumerate(r.deal.brains):
        won = r.engine.seats[seat].stack - r.deal.stacks[seat]  # type: ignore[union-attr]
        result.won[brain] += won
        result.hands[brain] += 1
        for step in r.steps.get(seat, ()):
            step.ret = won / BIG_BLIND
            result.steps.append(step)


def shuffled(rng: random.Random) -> tuple[Card, ...]:
    deck = full_deck()
    rng.shuffle(deck)
    return tuple(deck)


TABLE_SIZES = (2, 2, 3, 4, 5, 6, 6)


def training_deals(
    n: int,
    opponents: int,
    rng: random.Random,
    learner_share: float = 0.5,
    hard: int | None = None,
    hard_share: float = 0.5,
    sizes: Sequence[int] = TABLE_SIZES,
) -> Iterator[Deal]:
    """Random tables (sizes picked from `sizes`). Each seat is the learner (brain 0) with chance
    learner_share, else an opponent: the Hard bots (brain `hard`, when given) with chance
    hard_share, otherwise one of brains 1..opponents. There is always at least one learner.
    Hard bots get a random style of the acceptance match's. Stacks are mostly 100 big blinds,
    sometimes 20 to 250."""

    def opponent() -> int:
        if hard is not None and (opponents == 0 or rng.random() < hard_share):
            return hard
        return 0 if opponents == 0 else rng.randint(1, opponents)

    for _ in range(n):
        players = rng.choice(sizes)
        brains = [0 if rng.random() < learner_share else opponent() for _ in range(players)]
        if 0 not in brains:
            brains[rng.randrange(players)] = 0
        styles = tuple(rng.choice(STYLES) for _ in range(players)) if hard is not None else None
        if rng.random() < 0.7:
            stacks = [100 * BIG_BLIND] * players
        else:
            stacks = [rng.randint(20, 250) * BIG_BLIND for _ in range(players)]
        yield Deal(shuffled(rng), tuple(brains), tuple(stacks), rng.randrange(players), styles)


def duplicate_deals(
    deals: int,
    brains: list[int],
    rng: random.Random,
    stack: int = 100 * BIG_BLIND,
    styles: list[int] | None = None,
) -> Iterator[Deal]:
    """Like the backend's BotMatch: every deal once per seating rotation, so each brain gets
    every seat's cards and position and luck mostly cancels out. styles[i] goes with brains[i]."""
    n = len(brains)
    for _ in range(deals):
        deck = shuffled(rng)
        for rotation in range(n):
            seated = tuple(brains[(s + rotation) % n] for s in range(n))
            seat_styles = tuple(styles[(s + rotation) % n] for s in range(n)) if styles else None
            yield Deal(deck, seated, (stack,) * n, 0, seat_styles)
