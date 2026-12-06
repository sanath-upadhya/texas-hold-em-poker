"""The best five-card hand among five to seven cards: a copy of engine/HandEvaluator.java.

Results compare like EvaluatedHand: by category, then the tiebreaker ranks in order. Suits never
break ties, but best_five lists the same cards, in the same order, as the Java evaluator.
"""

from __future__ import annotations

from dataclasses import dataclass
from enum import IntEnum

from .cards import RANK_LABELS, Card

MIN_CARDS = 5
MAX_CARDS = 7
ACE = 12
FIVE = 3
SIX = 4


class HandRank(IntEnum):
    HIGH_CARD = 0
    ONE_PAIR = 1
    TWO_PAIR = 2
    THREE_OF_A_KIND = 3
    STRAIGHT = 4
    FLUSH = 5
    FULL_HOUSE = 6
    FOUR_OF_A_KIND = 7
    STRAIGHT_FLUSH = 8
    ROYAL_FLUSH = 9


@dataclass(frozen=True, slots=True)
class EvaluatedHand:
    rank: HandRank
    best_five: tuple[Card, ...]
    tiebreakers: tuple[int, ...]  # rank ordinals, most significant first

    def key(self) -> tuple[int, tuple[int, ...]]:
        return (int(self.rank), self.tiebreakers)

    def beats(self, other: EvaluatedHand) -> bool:
        return self.key() > other.key()

    def ties(self, other: EvaluatedHand) -> bool:
        return self.key() == other.key()

    def to_json(self) -> dict:
        """The shape the Java fixtures use."""
        return {
            "rank": self.rank.name,
            "bestFive": [c.code for c in self.best_five],
            "tiebreakers": [RANK_LABELS[r] for r in self.tiebreakers],
        }


def _high_first(c: Card) -> tuple[int, int]:
    return (-c.rank, c.suit)


def evaluate(cs: list[Card]) -> EvaluatedHand:
    if not MIN_CARDS <= len(cs) <= MAX_CARDS:
        raise ValueError(f"Need {MIN_CARDS} to {MAX_CARDS} cards, got {len(cs)}")
    if len(set(cs)) != len(cs):
        raise ValueError(f"Duplicate card in {cs}")
    ordered = sorted(cs, key=_high_first)
    by_rank: list[list[Card]] = [[] for _ in range(13)]
    by_suit: list[list[Card]] = [[] for _ in range(4)]
    for c in ordered:
        by_rank[c.rank].append(c)
        by_suit[c.suit].append(c)

    flush = None
    for suited in by_suit:
        if len(suited) >= 5:
            flush = suited
    if flush is not None:
        sf = _find_straight(flush)
        if sf is not None:
            high = sf[0].rank
            rank = HandRank.ROYAL_FLUSH if high == ACE else HandRank.STRAIGHT_FLUSH
            return EvaluatedHand(rank, tuple(sf), (high,))

    quads = _highest_with_count(by_rank, 4, None)
    if quads is not None:
        kicker = next(c for c in ordered if c.rank != quads)
        return EvaluatedHand(HandRank.FOUR_OF_A_KIND, tuple(by_rank[quads] + [kicker]), (quads, kicker.rank))

    trips = _highest_with_count(by_rank, 3, None)
    if trips is not None:
        pair = _highest_with_count(by_rank, 2, trips)
        if pair is not None:
            best = by_rank[trips][:3] + by_rank[pair][:2]
            return EvaluatedHand(HandRank.FULL_HOUSE, tuple(best), (trips, pair))

    if flush is not None:
        best = flush[:5]
        return EvaluatedHand(HandRank.FLUSH, tuple(best), tuple(c.rank for c in best))

    straight = _find_straight(ordered)
    if straight is not None:
        return EvaluatedHand(HandRank.STRAIGHT, tuple(straight), (straight[0].rank,))

    if trips is not None:
        return _grouped(HandRank.THREE_OF_A_KIND, ordered, by_rank, [trips])
    high_pair = _highest_with_count(by_rank, 2, None)
    if high_pair is not None:
        low_pair = _highest_with_count(by_rank, 2, high_pair)
        if low_pair is not None:
            return _grouped(HandRank.TWO_PAIR, ordered, by_rank, [high_pair, low_pair])
        return _grouped(HandRank.ONE_PAIR, ordered, by_rank, [high_pair])
    best = ordered[:5]
    return EvaluatedHand(HandRank.HIGH_CARD, tuple(best), tuple(c.rank for c in best))


def _grouped(rank: HandRank, ordered: list[Card], by_rank: list[list[Card]], groups: list[int]) -> EvaluatedHand:
    size = 3 if rank == HandRank.THREE_OF_A_KIND else 2
    best: list[Card] = []
    tiebreakers = list(groups)
    for g in groups:
        best.extend(by_rank[g][:size])
    for c in ordered:
        if len(best) == 5:
            break
        if c.rank not in groups:
            best.append(c)
            tiebreakers.append(c.rank)
    return EvaluatedHand(rank, tuple(best), tuple(tiebreakers))


def _highest_with_count(by_rank: list[list[Card]], count: int, except_rank: int | None) -> int | None:
    for r in range(12, -1, -1):
        if r != except_rank and len(by_rank[r]) >= count:
            return r
    return None


def _find_straight(ordered: list[Card]) -> list[Card] | None:
    top: list[Card | None] = [None] * 13
    for c in ordered:
        if top[c.rank] is None:
            top[c.rank] = c
    for high in range(12, SIX - 1, -1):
        run = top[high - 4 : high + 1]
        if all(c is not None for c in run):
            return [top[high], top[high - 1], top[high - 2], top[high - 3], top[high - 4]]  # type: ignore[list-item]
    if top[ACE] is not None and all(top[r] is not None for r in range(4)):
        return [top[3], top[2], top[1], top[0], top[ACE]]  # type: ignore[list-item]
    return None
