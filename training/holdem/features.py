"""What the model sees and what it can do.

The model gets one row of numbers (FEATURES of them) for each decision, built only from what the
player can see: their own two cards, the board, everyone's stacks and bets, and what's legal. It
answers with a score for each of the ACTIONS. The backend has to build exactly the same numbers
from its TableView (fixtures/features.jsonl checks the two agree), so keep this simple and change
FEATURE_VERSION whenever anything here changes.

Nothing here depends on the big blind: the table view doesn't carry it, so sizes are measured
against the pot and the stacks instead.
"""

from __future__ import annotations

from dataclasses import dataclass

from .cards import Card
from .evaluator import HandRank, evaluate

FEATURE_VERSION = 2

STREETS = ("PRE_FLOP", "FLOP", "TURN", "RIVER")
ACTIVE, FOLDED, ALL_IN = "ACTIVE", "FOLDED", "ALL_IN"

# What the model can choose. Raises are "raise to" the current bet plus a share of the pot after
# calling, kept between the smallest legal raise and all in.
FOLD, CHECK_CALL, RAISE_MIN, RAISE_HALF_POT, RAISE_POT, RAISE_TWO_POTS, ALL_IN_ACTION = range(7)
ACTIONS = ("FOLD", "CHECK_CALL", "RAISE_MIN", "RAISE_HALF_POT", "RAISE_POT", "RAISE_TWO_POTS", "ALL_IN")
POT_SHARES = {RAISE_HALF_POT: (1, 2), RAISE_POT: (1, 1), RAISE_TWO_POTS: (2, 1)}

FEATURE_NAMES = (
    # The two hole cards
    "high_rank",
    "low_rank",
    "pocket_pair",
    "suited",
    "gap",
    # The best hand with the board (all zero before the flop), one per HandRank
    *(f"made_{r.name.lower()}" for r in HandRank),
    "hole_cards_in_best_five",
    "pair_level",
    "flush_draw",
    "straight_outs",
    # The board
    "board_paired",
    "board_suited",
    "board_connected",
    "board_high",
    # Street
    *(f"street_{s.lower()}" for s in STREETS),
    # Betting, in pots and stacks
    "pot_odds",
    "call_vs_stack",
    "stack_to_pot",
    "bet_vs_pot",
    "my_bet_vs_pot",
    "min_raise_vs_pot",
    "can_check",
    "can_raise",
    "stack_share",
    # Other players
    "opponents_in_hand",
    "opponents_dealt",
    "opponents_all_in",
    "opponents_act_after",
    "on_button",
    "opponents_bet_this_street",
    # The hand so far (version 2)
    "preflop_raises",
    "i_raised_last_preflop",
    "preflop_raiser_in_hand",
    "flop_bet",
    "i_bet_flop_last",
    "turn_bet",
    "i_bet_turn_last",
    "raises_this_street",
    "preflop_share",
    "flop_share",
    "aggressor_acts_after_me",
    "i_am_last_aggressor",
)
FEATURES = len(FEATURE_NAMES)


@dataclass(frozen=True, slots=True)
class SeatView:
    seat: int
    stack: int
    street_bet: int
    status: str | None  # ACTIVE, FOLDED, ALL_IN; None = not dealt into this hand


@dataclass(frozen=True, slots=True)
class Observation:
    """A decision as the player to act sees it: the same things the backend's TableView has."""

    seat: int
    button: int
    street: str
    hole: tuple[Card, ...]
    board: tuple[Card, ...]
    pot: int  # everything put in this hand, this street's bets included
    current_bet: int
    seats: tuple[SeatView, ...]  # in seat order
    call_amount: int
    can_check: bool
    can_raise: bool
    min_raise_to: int
    max_raise_to: int
    # The streets so far, the current one included: (street, bets and raises, chips put in, the
    # last seat to bet or raise or -1). TableView.history in the backend.
    history: tuple[tuple[str, int, int, int], ...] = ()

    def me(self) -> SeatView:
        return next(s for s in self.seats if s.seat == self.seat)


def observe(engine, player_id: str) -> Observation:
    """The observation for the player to act on a holdem.engine.TableEngine."""
    h = engine.hand
    seat = engine.seat_of(player_id)
    legal = engine.legal_actions(player_id)
    if h is None or legal is None:
        raise ValueError(f"{player_id} isn't the player to act")
    seats = []
    for i, s in enumerate(engine.seats):
        if s is None:
            continue
        hs = h.players.get(i)
        seats.append(SeatView(i, s.stack, hs.street_bet if hs else 0, hs.status if hs else None))
    return Observation(
        seat=seat,
        button=engine.button_seat,
        street=h.street,
        hole=tuple(h.players[seat].hole),
        board=tuple(h.board),
        pot=sum(p.committed for p in h.players.values()),
        current_bet=h.current_bet,
        seats=tuple(seats),
        call_amount=legal.call_amount,
        can_check=legal.can_check,
        can_raise=legal.can_raise,
        min_raise_to=legal.min_raise_to,
        max_raise_to=legal.max_raise_to,
        history=tuple(engine.street_history()),
    )


def _cap(x: float, top: float) -> float:
    return min(x, top) / top


def features(o: Observation) -> list[float]:
    """The numbers the model reads, in FEATURE_NAMES order. Every value is between 0 and 1."""
    hi, lo = sorted((c.rank for c in o.hole), reverse=True)
    f: list[float] = [
        hi / 12,
        lo / 12,
        1.0 if hi == lo else 0.0,
        1.0 if o.hole[0].suit == o.hole[1].suit else 0.0,
        (hi - lo) / 12,
    ]
    f.extend(_made_hand(o.hole, o.board))
    f.extend(_board(o.board))
    f.extend(1.0 if o.street == s else 0.0 for s in STREETS)

    me = o.me()
    pot = max(o.pot, 1)
    call = o.call_amount
    deepest_other = max((s.stack for s in o.seats if s.seat != o.seat and s.status == ACTIVE), default=0)
    f.extend(
        [
            call / (pot + call) if call > 0 else 0.0,
            min(call / me.stack, 1.0) if me.stack > 0 else 1.0,
            _cap(min(me.stack, deepest_other) / pot, 20),
            _cap(o.current_bet / pot, 4),
            _cap(me.street_bet / pot, 4),
            _cap((o.min_raise_to - me.street_bet) / pot, 4) if o.can_raise else 0.0,
            1.0 if o.can_check else 0.0,
            1.0 if o.can_raise else 0.0,
            me.stack / (me.stack + pot),
        ]
    )

    others = [s for s in o.seats if s.seat != o.seat and s.status is not None]
    in_hand = [s for s in others if s.status != FOLDED]
    f.extend(
        [
            len(in_hand) / 9,
            len(others) / 9,
            sum(1 for s in others if s.status == ALL_IN) / 9,
            _acting_after(o) / 9,
            1.0 if o.seat == o.button else 0.0,
            sum(1 for s in in_hand if s.street_bet > 0) / 9,
        ]
    )
    f.extend(_history(o, pot))
    return f


def _history(o: Observation, pot: int) -> list[float]:
    """How the hand has gone: who bet or raised last on each street, how much betting there was,
    and where the pot came from. Earlier streets only count once they're over."""
    h = o.history
    if not h:
        return [0.0] * 12
    current = len(h) - 1
    raises = [r for _, r, _, _ in h]
    chips = [c for _, _, c, _ in h]
    aggressors = [a for _, _, _, a in h]
    in_hand = {s.seat for s in o.seats if s.status in (ACTIVE, ALL_IN)}

    def done(street: int) -> bool:
        return street < current

    last = next((a for a in reversed(aggressors) if a >= 0), -1)

    def order(seat: int) -> int:
        return (seat - o.button - 1) % 10

    return [
        min(raises[0], 4) / 4,
        1.0 if aggressors[0] == o.seat else 0.0,
        1.0 if aggressors[0] >= 0 and aggressors[0] != o.seat and aggressors[0] in in_hand else 0.0,
        1.0 if done(1) and raises[1] > 0 else 0.0,
        1.0 if done(1) and aggressors[1] == o.seat else 0.0,
        1.0 if done(2) and raises[2] > 0 else 0.0,
        1.0 if done(2) and aggressors[2] == o.seat else 0.0,
        min(raises[current], 4) / 4,
        chips[0] / pot,
        chips[1] / pot if current >= 1 else 0.0,
        1.0 if last >= 0 and last != o.seat and last in in_hand and order(last) > order(o.seat) else 0.0,
        1.0 if last == o.seat else 0.0,
    ]


def _acting_after(o: Observation) -> int:
    """Opponents who can still act and sit after this player in the after-the-flop order (from
    the seat left of the button round to the button)."""

    def order(seat: int) -> int:
        return (seat - o.button - 1) % 10

    mine = order(o.seat)
    return sum(1 for s in o.seats if s.seat != o.seat and s.status == ACTIVE and order(s.seat) > mine)


def _made_hand(hole: tuple[Card, ...], board: tuple[Card, ...]) -> list[float]:
    """HandRank one-hot, hole cards used, pair level, flush draw, straight outs."""
    out = [0.0] * (len(HandRank) + 4)
    if len(board) < 3:
        return out
    best = evaluate([*hole, *board])
    out[int(best.rank)] = 1.0
    i = len(HandRank)
    out[i] = sum(1 for c in best.best_five if c in hole) / 2
    if best.rank == HandRank.ONE_PAIR:
        out[i + 1] = _pair_level(best.tiebreakers[0], hole, board)
    if len(board) < 5:
        out[i + 2] = 1.0 if _flush_draw(hole, board) and best.rank < HandRank.FLUSH else 0.0
        if best.rank < HandRank.STRAIGHT:
            out[i + 3] = min(_straight_outs(hole, board), 2) / 2
    return out


def _pair_level(pair_rank: int, hole: tuple[Card, ...], board: tuple[Card, ...]) -> float:
    """1 overpair, 0.75 top pair, 0.5 second pair, 0.25 lower pair, 0 the pair is on the board."""
    hole_ranks = [c.rank for c in hole]
    board_ranks = sorted({c.rank for c in board}, reverse=True)
    if pair_rank not in hole_ranks:
        return 0.0
    if hole_ranks[0] == hole_ranks[1]:
        return 1.0 if pair_rank > board_ranks[0] else 0.25
    place = board_ranks.index(pair_rank)
    return 0.75 if place == 0 else 0.5 if place == 1 else 0.25


def _flush_draw(hole: tuple[Card, ...], board: tuple[Card, ...]) -> bool:
    for suit in range(4):
        if any(c.suit == suit for c in hole) and sum(1 for c in (*hole, *board) if c.suit == suit) == 4:
            return True
    return False


def _has_straight(ranks: set[int]) -> bool:
    bits = set(ranks)
    if 12 in bits:
        bits.add(-1)  # the ace plays low too
    return any(all(r + k in bits for k in range(5)) for r in range(-1, 9))


def _straight_outs(hole: tuple[Card, ...], board: tuple[Card, ...]) -> int:
    """How many ranks would give a straight that uses a hole card."""
    ranks = {c.rank for c in (*hole, *board)}
    board_ranks = {c.rank for c in board}
    outs = 0
    for r in range(13):
        if r in ranks:
            continue
        if _has_straight(ranks | {r}) and not _has_straight(board_ranks | {r}):
            outs += 1
    return outs


def _board(board: tuple[Card, ...]) -> list[float]:
    """Paired, suited (most of one suit), connected (most ranks in any five in a row), high card."""
    if not board:
        return [0.0, 0.0, 0.0, 0.0]
    ranks = [c.rank for c in board]
    most_suit = max(sum(1 for c in board if c.suit == s) for s in range(4))
    distinct = set(ranks)
    if 12 in distinct:
        distinct = distinct | {-1}
    connected = max(sum(1 for k in range(5) if r + k in distinct) for r in range(-1, 9))
    return [
        1.0 if len(set(ranks)) < len(ranks) else 0.0,
        most_suit / 5,
        connected / 5,
        max(ranks) / 12,
    ]


# ----------------------------------------------------------------------------------------------
# Actions
# ----------------------------------------------------------------------------------------------


def legal_mask(o: Observation) -> list[bool]:
    """Which ACTIONS are allowed: folding only when there's something to call, raises only when
    raising is legal."""
    return [not o.can_check, True, *([o.can_raise] * 5)]


def raise_to(o: Observation, action: int) -> int:
    """The "raise to" total for a raise action."""
    if action == RAISE_MIN:
        return o.min_raise_to
    if action == ALL_IN_ACTION:
        return o.max_raise_to
    num, den = POT_SHARES[action]
    target = o.current_bet + (o.pot + o.call_amount) * num // den
    return max(o.min_raise_to, min(target, o.max_raise_to))


def to_move(o: Observation, action: int) -> tuple[str, int]:
    """The engine move for an action: (FOLD | CHECK | CALL | BET | RAISE, raise-to amount)."""
    if action == FOLD:
        return ("FOLD", 0)
    if action == CHECK_CALL:
        return ("CHECK", 0) if o.can_check else ("CALL", 0)
    return ("BET" if o.current_bet == 0 else "RAISE", raise_to(o, action))


def action_for(o: Observation, kind: str, amount: int) -> int:
    """The nearest of ACTIONS to a move someone made (kind FOLD, CHECK, CALL or RAISE with its
    raise-to amount), for learning from recorded hands."""
    if kind == "FOLD":
        return FOLD if not o.can_check else CHECK_CALL
    if kind in ("CHECK", "CALL") or not o.can_raise:
        return CHECK_CALL
    if amount >= o.max_raise_to:
        return ALL_IN_ACTION
    sizes = [RAISE_MIN, RAISE_HALF_POT, RAISE_POT, RAISE_TWO_POTS]
    return min(sizes, key=lambda a: (abs(raise_to(o, a) - amount), a))
