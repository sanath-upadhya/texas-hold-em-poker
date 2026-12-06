"""Cards as in model/Card.java: two-letter codes such as "As" or "Td"."""

from __future__ import annotations

from dataclasses import dataclass

RANK_LABELS = "23456789TJQKA"  # Rank ordinals 0 (TWO) .. 12 (ACE)
SUIT_CODES = "cdhs"  # Suit ordinals: CLUBS, DIAMONDS, HEARTS, SPADES
DECK_SIZE = 52


@dataclass(frozen=True, slots=True)
class Card:
    rank: int  # 0 = two .. 12 = ace
    suit: int  # 0 = clubs .. 3 = spades

    @property
    def code(self) -> str:
        return RANK_LABELS[self.rank] + SUIT_CODES[self.suit]

    @staticmethod
    def of(code: str) -> Card:
        if len(code) != 2:
            raise ValueError(f"Card code must be 2 characters: {code!r}")
        rank = RANK_LABELS.find(code[0])
        suit = SUIT_CODES.find(code[1])
        if rank < 0 or suit < 0:
            raise ValueError(f"Unknown card code: {code!r}")
        return Card(rank, suit)

    def __str__(self) -> str:
        return self.code

    def __repr__(self) -> str:
        return f"Card({self.code})"


def cards(codes: list[str] | str) -> list[Card]:
    """Parses ["As", "Kd"] or "AsKd"."""
    if isinstance(codes, str):
        codes = [codes[i : i + 2] for i in range(0, len(codes), 2)]
    return [Card.of(c) for c in codes]


def codes(cs: list[Card]) -> list[str]:
    return [c.code for c in cs]


def full_deck() -> list[Card]:
    """Clubs two to ace, then diamonds, hearts, spades (like model/Deck.java before shuffling)."""
    return [Card(r, s) for s in range(4) for r in range(13)]
