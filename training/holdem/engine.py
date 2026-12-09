"""No-Limit Hold'em for one table: a line-by-line copy of engine/TableEngine.java.

Feed it commands with apply(); it returns the events that happened, or raises IllegalAction
without changing anything. Commands and events are dicts in the same JSON shape the Java parity
fixtures use (training/fixtures/engine.jsonl), so the two can be compared exactly:

    {"type": "SitDown", "playerId": "p1", "name": "Ann", "seat": 0, "stack": 1000}
    {"type": "StartHand", "deck": ["As", "Kd", ...]}          # 52 cards, top first
    {"type": "Act", "playerId": "p1", "action": "RAISE", "amount": 60}

The rules are documented on the Java class. One addition for replaying recorded hands:
StartHand may carry "button" to put the button on that seat instead of moving it on.
"""

from __future__ import annotations

from dataclasses import dataclass, field

from .cards import DECK_SIZE, Card
from .evaluator import MIN_CARDS, EvaluatedHand, evaluate

ACTIVE, FOLDED, ALL_IN = "ACTIVE", "FOLDED", "ALL_IN"
STREETS = ["PRE_FLOP", "FLOP", "TURN", "RIVER", "SHOWDOWN"]


class IllegalAction(Exception):
    """The command isn't allowed now; the table is unchanged."""


@dataclass(frozen=True, slots=True)
class TableConfig:
    small_blind: int
    big_blind: int
    ante: int
    max_seats: int

    def __post_init__(self) -> None:
        if self.small_blind <= 0:
            raise ValueError("smallBlind must be positive")
        if self.big_blind < self.small_blind:
            raise ValueError("bigBlind must be at least smallBlind")
        if self.ante < 0:
            raise ValueError("ante must not be negative")
        if not 2 <= self.max_seats <= 10:
            raise ValueError("maxSeats must be between 2 and 10")


@dataclass(frozen=True, slots=True)
class LegalActions:
    seat: int
    can_check: bool
    call_amount: int
    can_raise: bool
    min_raise_to: int
    max_raise_to: int


@dataclass(slots=True)
class _SeatData:
    player_id: str
    name: str
    stack: int
    sitting_out: bool = False


@dataclass(slots=True)
class _HandSeat:
    hole: list[Card] = field(default_factory=list)
    status: str = ACTIVE
    street_bet: int = 0
    committed: int = 0
    acted: bool = False
    acted_at_raise: int = -1


@dataclass(slots=True)
class _Hand:
    deck: list[Card]
    order: list[int]
    next_card: int = 0
    players: dict[int, _HandSeat] = field(default_factory=dict)
    board: list[Card] = field(default_factory=list)
    street: str = "PRE_FLOP"
    to_act: int = -1
    current_bet: int = 0
    last_raise_size: int = 0
    full_raises: int = 0
    last_aggressor: int = -1
    # Per street (pre-flop to river): bets and raises, the last seat to bet or raise (or -1), and
    # the chips in the pot when the street began. For the bots' view of the hand so far.
    raises: list[int] = field(default_factory=lambda: [0, 0, 0, 0])
    aggressors: list[int] = field(default_factory=lambda: [-1, -1, -1, -1])
    committed_before: list[int] = field(default_factory=lambda: [0, 0, 0, 0])

    def draw(self) -> Card:
        c = self.deck[self.next_card]
        self.next_card += 1
        return c


@dataclass(frozen=True, slots=True)
class _Showable:
    player_id: str
    cards: list[Card]
    board: list[Card]


def _codes(cs: list[Card]) -> list[str]:
    return [c.code for c in cs]


def build_pots(committed: dict[int, int], live: set[int]) -> list[tuple[int, list[int]]]:
    """engine/Pots.java: (amount, eligible seats in seat order), main pot first."""
    levels = sorted({committed.get(s, 0) for s in live if committed.get(s, 0) > 0})
    pots: list[tuple[int, list[int]]] = []
    previous = 0
    for level in levels:
        amount = sum(max(0, min(c, level) - previous) for c in committed.values())
        eligible = [s for s in sorted(live) if committed.get(s, 0) >= level]
        if pots and pots[-1][1] == eligible:
            last = pots.pop()
            pots.append((last[0] + amount, eligible))
        else:
            pots.append((amount, eligible))
        previous = level
    leftover = sum(max(0, c - previous) for c in committed.values())
    if leftover > 0 and pots:
        last = pots.pop()
        pots.append((last[0] + leftover, last[1]))
    return pots


class TableEngine:
    def __init__(self, config: TableConfig) -> None:
        self.config = config
        self.seats: list[_SeatData | None] = [None] * config.max_seats
        self.button_seat = -1
        self.hand_number = 0
        self.chips_on_table = 0
        self.hand: _Hand | None = None
        self._showable: dict[int, _Showable] = {}

    # ------------------------------------------------------------------------------------------
    # Reading the table
    # ------------------------------------------------------------------------------------------

    def is_hand_running(self) -> bool:
        return self.hand is not None

    def players_ready_for_hand(self) -> int:
        return sum(1 for s in self.seats if s is not None and not s.sitting_out and s.stack > 0)

    def player_to_act(self) -> str | None:
        if self.hand is None or self.hand.to_act < 0:
            return None
        return self.seats[self.hand.to_act].player_id  # type: ignore[union-attr]

    def seat_of(self, player_id: str) -> int:
        return self._find_seat(player_id)

    def legal_actions(self, player_id: str) -> LegalActions | None:
        h = self.hand
        if h is None or h.to_act < 0 or self.seats[h.to_act].player_id != player_id:  # type: ignore[union-attr]
            return None
        return self._legal(h.to_act)

    def can_show_cards(self, player_id: str) -> bool:
        s = self._showable.get(self._find_seat(player_id))
        return self.hand is None and s is not None and s.player_id == player_id

    # ------------------------------------------------------------------------------------------
    # Commands
    # ------------------------------------------------------------------------------------------

    def apply(self, command: dict) -> list[dict]:
        events: list[dict] = []
        kind = command["type"]
        if kind == "SitDown":
            self._sit_down(command, events)
        elif kind == "StandUp":
            self._stand_up(command["playerId"], events)
        elif kind == "SitOut":
            self._set_sitting_out(command["playerId"], True, events)
        elif kind == "SitIn":
            self._set_sitting_out(command["playerId"], False, events)
        elif kind == "StartHand":
            self._start_hand(command, events)
        elif kind == "Act":
            self._act(command["playerId"], command["action"], int(command.get("amount", 0)), events)
        elif kind == "Timeout":
            self._timeout(command["playerId"], events)
        elif kind == "ShowCards":
            self._show_cards(command["playerId"], events)
        else:
            raise ValueError(f"Unknown command {kind}")
        self._check_chips_conserved()
        return events

    def _sit_down(self, c: dict, events: list[dict]) -> None:
        seat, player_id, stack = c["seat"], c["playerId"], c["stack"]
        if seat < 0 or seat >= len(self.seats):
            raise IllegalAction(f"No seat {seat}")
        if self.seats[seat] is not None:
            raise IllegalAction(f"Seat {seat} is taken")
        if self._find_seat(player_id) >= 0:
            raise IllegalAction("Already seated at this table")
        if stack <= 0:
            raise IllegalAction("Buy-in must be positive")
        self.seats[seat] = _SeatData(player_id, c["name"], stack)
        self.chips_on_table += stack
        events.append({"type": "PlayerSatDown", "seat": seat, "playerId": player_id, "name": c["name"], "stack": stack})

    def _stand_up(self, player_id: str, events: list[dict]) -> None:
        seat = self._require_seat(player_id)
        if self.hand is not None and seat in self.hand.players:
            raise IllegalAction("Can't leave until this hand ends; sit out instead")
        s = self.seats[seat]
        self.seats[seat] = None
        self.chips_on_table -= s.stack  # type: ignore[union-attr]
        events.append({"type": "PlayerStoodUp", "seat": seat, "playerId": s.player_id, "stack": s.stack})  # type: ignore[union-attr]

    def _set_sitting_out(self, player_id: str, out: bool, events: list[dict]) -> None:
        seat = self._require_seat(player_id)
        s = self.seats[seat]
        if s.sitting_out == out:  # type: ignore[union-attr]
            return
        s.sitting_out = out  # type: ignore[union-attr]
        events.append({"type": "PlayerSatOut" if out else "PlayerSatIn", "seat": seat})

    # ------------------------------------------------------------------------------------------
    # Starting a hand
    # ------------------------------------------------------------------------------------------

    def _start_hand(self, c: dict, events: list[dict]) -> None:
        if self.hand is not None:
            raise IllegalAction("A hand is already running")
        if self.players_ready_for_hand() < 2:
            raise IllegalAction("Need at least two players with chips")
        deck = [d if isinstance(d, Card) else Card.of(d) for d in c["deck"]]
        if len(deck) != DECK_SIZE or len(set(deck)) != DECK_SIZE:
            raise IllegalAction("Deck must hold 52 different cards")
        button = c.get("button")
        if button is not None:
            s = self.seats[button] if 0 <= button < len(self.seats) else None
            if s is None or s.sitting_out or s.stack <= 0:
                raise IllegalAction(f"Seat {button} can't have the button")

        self._showable.clear()
        self.hand_number += 1
        self.button_seat = button if button is not None else self._next_ready_seat(self.button_seat)
        order: list[int] = []
        seat = self._next_ready_seat(self.button_seat)
        while True:
            order.append(seat)
            if seat == self.button_seat:
                break
            seat = self._next_ready_seat(seat)
        h = self.hand = _Hand(deck, order)
        for s in order:
            h.players[s] = _HandSeat()
        events.append(
            {
                "type": "HandStarted",
                "handNumber": self.hand_number,
                "buttonSeat": self.button_seat,
                "seats": list(order),
            }
        )

        cfg = self.config
        if cfg.ante > 0:
            for s in order:
                self._post(s, cfg.ante, "ANTE", False, events)
        heads_up = len(order) == 2
        sb_seat = self.button_seat if heads_up else order[0]
        bb_seat = order[0] if heads_up else order[1]
        self._post(sb_seat, cfg.small_blind, "SMALL_BLIND", True, events)
        self._post(bb_seat, cfg.big_blind, "BIG_BLIND", True, events)
        h.current_bet = cfg.big_blind
        h.last_raise_size = cfg.big_blind

        for _ in range(2):
            for s in order:
                h.players[s].hole.append(h.draw())
        for s in order:
            events.append({"type": "HoleCardsDealt", "seat": s, "cards": _codes(h.players[s].hole)})

        self._progress(bb_seat, events)

    def _post(self, seat: int, amount: int, kind: str, live: bool, events: list[dict]) -> None:
        s = self.seats[seat]
        hs = self.hand.players[seat]  # type: ignore[union-attr]
        paid = min(amount, s.stack)  # type: ignore[union-attr]
        if paid == 0:
            return
        s.stack -= paid  # type: ignore[union-attr]
        hs.committed += paid
        if live:
            hs.street_bet += paid
        if s.stack == 0:  # type: ignore[union-attr]
            hs.status = ALL_IN
        events.append({"type": "ForcedBetPosted", "seat": seat, "bet": kind, "amount": paid, "allIn": s.stack == 0})  # type: ignore[union-attr]

    # ------------------------------------------------------------------------------------------
    # Betting
    # ------------------------------------------------------------------------------------------

    def _timeout(self, player_id: str, events: list[dict]) -> None:
        seat = self._require_turn(player_id)
        self._act(player_id, "CHECK" if self._legal(seat).can_check else "FOLD", 0, events)

    def _legal(self, seat: int) -> LegalActions:
        h = self.hand
        hs = h.players[seat]  # type: ignore[union-attr]
        stack = self.seats[seat].stack  # type: ignore[union-attr]
        to_call = max(0, h.current_bet - hs.street_bet)  # type: ignore[union-attr]
        call_amount = min(to_call, stack)
        reopened = not hs.acted or h.full_raises > hs.acted_at_raise  # type: ignore[union-attr]
        can_raise = reopened and stack > to_call
        max_raise_to = hs.street_bet + stack
        full_min = self.config.big_blind if h.current_bet == 0 else h.current_bet + h.last_raise_size  # type: ignore[union-attr]
        min_raise_to = min(full_min, max_raise_to) if can_raise else 0
        return LegalActions(seat, to_call == 0, call_amount, can_raise, min_raise_to, max_raise_to if can_raise else 0)

    def _act(self, player_id: str, kind: str, amount: int, events: list[dict]) -> None:
        seat = self._require_turn(player_id)
        legal = self._legal(seat)
        h = self.hand
        s = self.seats[seat]
        hs = h.players[seat]  # type: ignore[union-attr]

        if kind == "ALL_IN":
            to_call = h.current_bet - hs.street_bet  # type: ignore[union-attr]
            if s.stack <= to_call:  # type: ignore[union-attr]
                kind = "CALL"
            elif not legal.can_raise:
                raise IllegalAction("You can't raise now; call or fold")
            else:
                kind = "BET" if h.current_bet == 0 else "RAISE"  # type: ignore[union-attr]
                amount = legal.max_raise_to

        if kind == "FOLD":
            hs.status = FOLDED
            added = 0
        elif kind == "CHECK":
            if not legal.can_check:
                raise IllegalAction(f"Can't check facing a bet of {h.current_bet}")  # type: ignore[union-attr]
            added = 0
        elif kind == "CALL":
            if legal.call_amount == 0:
                raise IllegalAction("Nothing to call; check instead")
            added = legal.call_amount
        elif kind in ("BET", "RAISE"):
            kind = "BET" if h.current_bet == 0 else "RAISE"  # type: ignore[union-attr]
            if not legal.can_raise:
                raise IllegalAction("You can't raise now")
            if amount < legal.min_raise_to or amount > legal.max_raise_to:
                raise IllegalAction(f"Raise to between {legal.min_raise_to} and {legal.max_raise_to}")
            raise_size = amount - h.current_bet  # type: ignore[union-attr]
            if raise_size >= h.last_raise_size:  # type: ignore[union-attr]
                h.last_raise_size = raise_size  # type: ignore[union-attr]
                h.full_raises += 1  # type: ignore[union-attr]
            h.current_bet = amount  # type: ignore[union-attr]
            h.last_aggressor = seat  # type: ignore[union-attr]
            h.raises[STREETS.index(h.street)] += 1  # type: ignore[union-attr]
            h.aggressors[STREETS.index(h.street)] = seat  # type: ignore[union-attr]
            added = amount - hs.street_bet
        else:
            raise ValueError(f"Unhandled action {kind}")

        if added > 0:
            s.stack -= added  # type: ignore[union-attr]
            hs.street_bet += added
            hs.committed += added
        reported = kind
        if s.stack == 0 and added > 0:  # type: ignore[union-attr]
            hs.status = ALL_IN
            reported = "ALL_IN"
        hs.acted = True
        hs.acted_at_raise = h.full_raises  # type: ignore[union-attr]
        h.to_act = -1  # type: ignore[union-attr]
        events.append(
            {
                "type": "ActionTaken",
                "seat": seat,
                "action": reported,
                "added": added,
                "streetBet": hs.street_bet,
                "stackAfter": s.stack,
            }
        )  # type: ignore[union-attr]
        self._progress(seat, events)

    def _progress(self, last_seat: int, events: list[dict]) -> None:
        h = self.hand
        assert h is not None
        while True:
            if len(self._live_seats()) == 1:
                self._return_uncalled_bet(events)
                self._award_to_last_player(events)
                return
            nxt = self._next_to_act(last_seat)
            if nxt >= 0:
                h.to_act = nxt
                legal = self._legal(nxt)
                events.append(
                    {
                        "type": "ActionRequired",
                        "seat": legal.seat,
                        "canCheck": legal.can_check,
                        "callAmount": legal.call_amount,
                        "canRaise": legal.can_raise,
                        "minRaiseTo": legal.min_raise_to,
                        "maxRaiseTo": legal.max_raise_to,
                    }
                )
                return
            self._return_uncalled_bet(events)
            for hs in h.players.values():
                hs.street_bet = 0
                hs.acted = False
                hs.acted_at_raise = -1
            if h.street == "RIVER":
                self._showdown(events)
                return
            h.current_bet = 0
            h.last_raise_size = self.config.big_blind
            h.full_raises = 0
            h.last_aggressor = -1
            h.street = STREETS[STREETS.index(h.street) + 1]
            h.committed_before[STREETS.index(h.street)] = self._committed()
            h.draw()  # burn
            dealt = [h.draw() for _ in range(3 if h.street == "FLOP" else 1)]
            h.board.extend(dealt)
            events.append({"type": "StreetDealt", "street": h.street, "cards": _codes(dealt), "board": _codes(h.board)})
            last_seat = self.button_seat

    def _committed(self) -> int:
        return sum(p.committed for p in self.hand.players.values())  # type: ignore[union-attr]

    def street_history(self) -> list[tuple[str, int, int, int]]:
        """The running hand's streets so far, the current one included (as TableView.history):
        (street, bets and raises, chips put in, last seat to bet or raise or -1)."""
        h = self.hand
        if h is None:
            return []
        current = min(STREETS.index(h.street), 3)
        pot = self._committed()
        out = []
        for i in range(current + 1):
            end = h.committed_before[i + 1] if i < current else pot
            out.append((STREETS[i], h.raises[i], end - h.committed_before[i], h.aggressors[i]))
        return out

    def _next_to_act(self, after_seat: int) -> int:
        h = self.hand
        can_bet = [s for s in h.order if h.players[s].status == ACTIVE]  # type: ignore[union-attr]
        if not can_bet:
            return -1
        if len(can_bet) == 1 and h.players[can_bet[0]].street_bet >= h.current_bet:  # type: ignore[union-attr]
            return -1
        n = len(self.seats)
        for step in range(1, n + 1):
            seat = (after_seat + step) % n
            hs = h.players.get(seat)  # type: ignore[union-attr]
            if hs is not None and hs.status == ACTIVE and (not hs.acted or hs.street_bet < h.current_bet):  # type: ignore[union-attr]
                return seat
        return -1

    def _return_uncalled_bet(self, events: list[dict]) -> None:
        h = self.hand
        top, top_bet, second = -1, 0, 0
        for seat, hs in h.players.items():  # type: ignore[union-attr]
            bet = hs.street_bet
            if bet > top_bet:
                second = top_bet
                top_bet = bet
                top = seat
            elif bet > second:
                second = bet
        excess = top_bet - second
        if top < 0 or excess <= 0:
            return
        hs = h.players[top]  # type: ignore[union-attr]
        hs.street_bet -= excess
        hs.committed -= excess
        self.seats[top].stack += excess  # type: ignore[union-attr]
        if hs.status == ALL_IN:
            hs.status = ACTIVE
        h.current_bet = second  # type: ignore[union-attr]
        events.append({"type": "UncalledBetReturned", "seat": top, "amount": excess})

    # ------------------------------------------------------------------------------------------
    # Ending a hand
    # ------------------------------------------------------------------------------------------

    def _award_to_last_player(self, events: list[dict]) -> None:
        h = self.hand
        winner = next(iter(self._live_seats()))
        total = sum(p.committed for p in h.players.values())  # type: ignore[union-attr]
        if total > 0:
            self.seats[winner].stack += total  # type: ignore[union-attr]
            events.append(
                {
                    "type": "PotAwarded",
                    "potIndex": 0,
                    "amount": total,
                    "eligibleSeats": [winner],
                    "winnings": [[winner, total]],
                }
            )
        self._end_hand(events, {winner: list(h.players[winner].hole)})  # type: ignore[union-attr]

    def _showdown(self, events: list[dict]) -> None:
        h = self.hand
        assert h is not None
        h.street = "SHOWDOWN"
        h.to_act = -1
        live = self._live_seats()
        first = (
            h.last_aggressor
            if h.last_aggressor >= 0 and h.last_aggressor in live
            else self._next_live_seat(self.button_seat, live)
        )
        committed = {s: hs.committed for s, hs in sorted(h.players.items())}
        pots = build_pots(committed, live)
        anyone_all_in = any(h.players[s].status == ALL_IN for s in live)

        evaluated: dict[int, EvaluatedHand] = {}
        mucked: dict[int, list[Card]] = {}
        best_shown: dict[int, EvaluatedHand] = {}
        seat = first
        while True:
            hs = h.players[seat]
            best = evaluate(hs.hole + h.board)
            evaluated[seat] = best
            could_win = False
            for i, (_, eligible) in enumerate(pots):
                if len(eligible) < 2 or seat not in eligible:
                    continue
                shown = best_shown.get(i)
                if shown is None or not shown.beats(best):
                    could_win = True
            if anyone_all_in or could_win:
                for i, (_, eligible) in enumerate(pots):
                    if seat in eligible:
                        a = best_shown.get(i)
                        best_shown[i] = best if a is None or best.beats(a) else a
                events.append({"type": "HandShown", "seat": seat, "cards": _codes(hs.hole), "hand": best.to_json()})
            else:
                mucked[seat] = list(hs.hole)
                events.append({"type": "HandMucked", "seat": seat})
            seat = self._next_live_seat(seat, live)
            if seat == first:
                break

        for i, (amount, eligible) in enumerate(pots):
            winners: list[int] = []
            top: EvaluatedHand | None = None
            for s in h.order:
                if s not in eligible:
                    continue
                e = evaluated[s]
                if top is None or e.beats(top):
                    top = e
                    winners = [s]
                elif e.ties(top):
                    winners.append(s)
            share, odd = divmod(amount, len(winners))
            winnings = []
            for w, s in enumerate(winners):
                won = share + (1 if w < odd else 0)
                self.seats[s].stack += won  # type: ignore[union-attr]
                winnings.append([s, won])
            events.append(
                {
                    "type": "PotAwarded",
                    "potIndex": i,
                    "amount": amount,
                    "eligibleSeats": list(eligible),
                    "winnings": winnings,
                }
            )
        self._end_hand(events, mucked)

    def _end_hand(self, events: list[dict], hidden: dict[int, list[Card]]) -> None:
        h = self.hand
        stacks = [[s, self.seats[s].stack] for s in sorted(h.order)]  # type: ignore[union-attr]
        board = list(h.board)  # type: ignore[union-attr]
        for seat, cs in hidden.items():
            self._showable[seat] = _Showable(self.seats[seat].player_id, cs, board)  # type: ignore[union-attr]
        self.hand = None
        events.append({"type": "HandEnded", "handNumber": self.hand_number, "stacks": stacks})

    def _show_cards(self, player_id: str, events: list[dict]) -> None:
        seat = self._require_seat(player_id)
        if not self.can_show_cards(player_id):
            raise IllegalAction(
                "You can show your cards only after the hand ends"
                if self.hand is not None
                else "You have no hidden cards to show from the last hand"
            )
        s = self._showable.pop(seat)
        best = None
        if len(s.cards) + len(s.board) >= MIN_CARDS:
            best = evaluate(s.cards + s.board).to_json()
        events.append(
            {"type": "CardsShown", "handNumber": self.hand_number, "seat": seat, "cards": _codes(s.cards), "hand": best}
        )

    # ------------------------------------------------------------------------------------------
    # Helpers
    # ------------------------------------------------------------------------------------------

    def _live_seats(self) -> list[int]:
        return sorted(s for s, hs in self.hand.players.items() if hs.status != FOLDED)  # type: ignore[union-attr]

    def _next_live_seat(self, after_seat: int, live: list[int]) -> int:
        n = len(self.seats)
        for step in range(1, n + 1):
            seat = (after_seat + step) % n
            if seat in live:
                return seat
        raise RuntimeError("No live seat")

    def _next_ready_seat(self, after_seat: int) -> int:
        n = len(self.seats)
        for step in range(1, n + 1):
            seat = (after_seat + step) % n
            s = self.seats[seat]
            if s is not None and not s.sitting_out and s.stack > 0:
                return seat
        raise RuntimeError("No player ready")

    def _find_seat(self, player_id: str) -> int:
        for i, s in enumerate(self.seats):
            if s is not None and s.player_id == player_id:
                return i
        return -1

    def _require_seat(self, player_id: str) -> int:
        seat = self._find_seat(player_id)
        if seat < 0:
            raise IllegalAction("Not seated at this table")
        return seat

    def _require_turn(self, player_id: str) -> int:
        seat = self._require_seat(player_id)
        if self.hand is None or self.hand.to_act != seat:
            raise IllegalAction("It's not your turn")
        return seat

    def _check_chips_conserved(self) -> None:
        total = sum(s.stack for s in self.seats if s is not None)
        if self.hand is not None:
            total += sum(hs.committed for hs in self.hand.players.values())
        if total != self.chips_on_table:
            raise RuntimeError(f"Chips not conserved: table holds {total}, expected {self.chips_on_table}")
