package com.poker.holdem.engine;

import com.poker.holdem.engine.Command.Act;
import com.poker.holdem.engine.Command.SitDown;
import com.poker.holdem.engine.Command.SitIn;
import com.poker.holdem.engine.Command.ShowCards;
import com.poker.holdem.engine.Command.SitOut;
import com.poker.holdem.engine.Command.StandUp;
import com.poker.holdem.engine.Command.StartHand;
import com.poker.holdem.engine.Command.Timeout;
import com.poker.holdem.engine.TableEvent.ActionRequired;
import com.poker.holdem.engine.TableEvent.ActionTaken;
import com.poker.holdem.engine.TableEvent.CardsShown;
import com.poker.holdem.engine.TableEvent.ForcedBet;
import com.poker.holdem.engine.TableEvent.ForcedBetPosted;
import com.poker.holdem.engine.TableEvent.HandEnded;
import com.poker.holdem.engine.TableEvent.HandMucked;
import com.poker.holdem.engine.TableEvent.HandShown;
import com.poker.holdem.engine.TableEvent.HandStarted;
import com.poker.holdem.engine.TableEvent.HoleCardsDealt;
import com.poker.holdem.engine.TableEvent.PlayerSatDown;
import com.poker.holdem.engine.TableEvent.PlayerSatIn;
import com.poker.holdem.engine.TableEvent.PlayerSatOut;
import com.poker.holdem.engine.TableEvent.PlayerStoodUp;
import com.poker.holdem.engine.TableEvent.PotAwarded;
import com.poker.holdem.engine.TableEvent.StreetDealt;
import com.poker.holdem.engine.TableEvent.UncalledBetReturned;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.model.BettingRound;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.Deck;
import com.poker.holdem.model.EvaluatedHand;
import com.poker.holdem.model.PlayerStatus;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The rules of No-Limit Texas Hold'em for one table: seating, blinds and antes, betting rounds,
 * side pots and showdown.
 *
 * <p>Feed it {@link Command}s with {@link #apply}; it answers with the {@link TableEvent}s that
 * happened, or throws {@link IllegalActionException} without changing anything. It has no clock,
 * no randomness, no I/O and no locks: one thread (the table actor) owns an engine, and the same
 * commands always produce the same table, which is what makes replay after a crash possible.
 *
 * <p>Rules worth knowing:
 * <ul>
 *   <li>Heads-up, the button posts the small blind and acts first before the flop.
 *   <li>The minimum raise is the size of the last full bet or raise (at least the big blind). An
 *       all-in for less than that does not reopen betting for players who already acted.
 *   <li>A player short of a blind posts what they have; the amount to call is still the full big
 *       blind.
 *   <li>Any part of a bet nobody matched is returned before pots are built.
 *   <li>If at most one player can still bet, the remaining cards are dealt with no more betting.
 *   <li>Showdown goes in order, starting with the last bettor or raiser on the river (or left of
 *       the button). The first player shows; each next player shows only if their hand beats or
 *       ties the best hand shown so far for some pot they can win, otherwise they muck (their cards
 *       stay hidden; they could not win anything). If anyone is all-in, every hand is shown. Odd
 *       chips of a split pot go to the winners closest to the left of the button.
 *   <li>Between hands, a player whose cards stayed hidden in the hand that just ended (won without
 *       a showdown, or mucked) may still show them ({@link ShowCards}) until the next hand starts.
 *   <li>The button moves to the next player dealt in each hand (no dead button).
 * </ul>
 */
public final class TableEngine {

    private final TableConfig config;
    private final SeatData[] seats;
    private int buttonSeat = -1;
    private int handNumber;
    private long chipsOnTable;
    private Hand hand;
    /** Hidden cards from the hand that just ended that their players may still show, by seat. */
    private final Map<Integer, Showable> showable = new HashMap<>();

    public TableEngine(TableConfig config) {
        this.config = Objects.requireNonNull(config, "config");
        this.seats = new SeatData[config.maxSeats()];
    }

    public TableConfig config() {
        return config;
    }

    /** A seated player as saved between hands. */
    public record SeatSnapshot(int seat, String playerId, String name, long stack, boolean sittingOut) {}

    /** Everything needed to rebuild the table between hands. */
    public record Snapshot(int buttonSeat, int handNumber, List<SeatSnapshot> seats) {
        public Snapshot {
            seats = List.copyOf(seats);
        }
    }

    /** Rebuilds a table between hands, e.g. after a restart, from a {@link #snapshot()}. */
    public static TableEngine restore(TableConfig config, Snapshot snapshot) {
        TableEngine engine = new TableEngine(config);
        for (SeatSnapshot s : snapshot.seats()) {
            if (s.seat() < 0 || s.seat() >= engine.seats.length || engine.seats[s.seat()] != null) {
                throw new IllegalArgumentException("Bad seat in snapshot: " + s);
            }
            SeatData data = new SeatData(s.playerId(), s.name(), s.stack());
            data.sittingOut = s.sittingOut();
            engine.seats[s.seat()] = data;
            engine.chipsOnTable += s.stack();
        }
        engine.buttonSeat = snapshot.buttonSeat();
        engine.handNumber = snapshot.handNumber();
        return engine;
    }

    /** The table between hands. Replaying a hand's commands on {@link #restore} of it rebuilds the hand. */
    public Snapshot snapshot() {
        if (hand != null) {
            throw new IllegalStateException("Can't snapshot during a hand");
        }
        List<SeatSnapshot> list = new ArrayList<>();
        for (int i = 0; i < seats.length; i++) {
            SeatData s = seats[i];
            if (s != null) {
                list.add(new SeatSnapshot(i, s.playerId, s.name, s.stack, s.sittingOut));
            }
        }
        return new Snapshot(buttonSeat, handNumber, list);
    }

    /** True if the player was dealt into the running hand (even if they folded). */
    public boolean isInHand(String playerId) {
        int seat = findSeat(playerId);
        return hand != null && seat >= 0 && hand.players.containsKey(seat);
    }

    /** The player's seat, or -1 if they are not seated. */
    public int seatOf(String playerId) {
        return findSeat(playerId);
    }

    /** Applies one command. Throws {@link IllegalActionException}, changing nothing, if not allowed. */
    public List<TableEvent> apply(Command command) {
        List<TableEvent> events = new ArrayList<>();
        switch (command) {
            case SitDown c -> sitDown(c, events);
            case StandUp c -> standUp(c, events);
            case SitOut c -> setSittingOut(c.playerId(), true, events);
            case SitIn c -> setSittingOut(c.playerId(), false, events);
            case StartHand c -> startHand(c, events);
            case Act c -> act(c.playerId(), c.type(), c.amount(), events);
            case Timeout c -> timeout(c, events);
            case ShowCards c -> showCards(c, events);
        }
        checkChipsConserved();
        return events;
    }

    public boolean isHandRunning() {
        return hand != null;
    }

    public int handNumber() {
        return handNumber;
    }

    /** Seated players with chips who are not sitting out: a hand needs at least two. */
    public int playersReadyForHand() {
        int n = 0;
        for (SeatData s : seats) {
            if (s != null && !s.sittingOut && s.stack > 0) {
                n++;
            }
        }
        return n;
    }

    /** The player whose turn it is, if any. */
    public Optional<String> playerToAct() {
        if (hand == null || hand.toAct < 0) {
            return Optional.empty();
        }
        return Optional.of(seats[hand.toAct].playerId);
    }

    /** What the player to act may do; empty if it is not this player's turn. */
    public Optional<LegalActions> legalActions(String playerId) {
        if (hand == null || hand.toAct < 0 || !seats[hand.toAct].playerId.equals(playerId)) {
            return Optional.empty();
        }
        return Optional.of(legal(hand.toAct));
    }

    /** The total chips the table holds: every stack plus everything in the pot. */
    public long chipsOnTable() {
        return chipsOnTable;
    }

    /** The table as {@code viewerId} may see it (null or an unseated id sees no hole cards). */
    public TableView view(String viewerId) {
        List<TableView.SeatView> seatViews = new ArrayList<>();
        for (int i = 0; i < seats.length; i++) {
            SeatData s = seats[i];
            if (s == null) {
                continue;
            }
            HandSeat hs = hand == null ? null : hand.players.get(i);
            boolean mine = s.playerId.equals(viewerId);
            seatViews.add(new TableView.SeatView(
                    i, s.playerId, s.name, s.stack, s.sittingOut,
                    hs == null ? null : hs.status,
                    hs == null ? 0 : hs.streetBet,
                    hs != null && mine ? List.copyOf(hs.hole) : List.of()));
        }
        Optional<LegalActions> legal = viewerId == null ? Optional.empty() : legalActions(viewerId);
        if (hand == null) {
            return new TableView(handNumber, buttonSeat, null, List.of(), 0, 0, -1, seatViews, legal,
                    viewerId != null && canShowCards(viewerId));
        }
        long pot = committed();
        return new TableView(handNumber, buttonSeat, hand.street, List.copyOf(hand.board), pot,
                hand.currentBet, hand.toAct, seatViews, legal, false, history(pot));
    }

    private long committed() {
        return hand.players.values().stream().mapToLong(p -> p.committed).sum();
    }

    /** The streets so far, the current one included, with its chips counted up to now. */
    private List<TableView.StreetHistory> history(long pot) {
        int current = Math.min(hand.street.ordinal(), BettingRound.RIVER.ordinal());
        List<TableView.StreetHistory> out = new ArrayList<>(current + 1);
        for (int i = 0; i <= current; i++) {
            long end = i < current ? hand.committedBefore[i + 1] : pot;
            out.add(new TableView.StreetHistory(BettingRound.values()[i], hand.raises[i],
                    end - hand.committedBefore[i], hand.aggressors[i]));
        }
        return List.copyOf(out);
    }

    /** True if the player may show the cards they kept hidden in the hand that just ended. */
    public boolean canShowCards(String playerId) {
        int seat = findSeat(playerId);
        Showable s = showable.get(seat);
        return hand == null && s != null && s.playerId().equals(playerId);
    }

    // ---------------------------------------------------------------------------------------
    // Seating
    // ---------------------------------------------------------------------------------------

    private void sitDown(SitDown c, List<TableEvent> events) {
        if (c.seat() < 0 || c.seat() >= seats.length) {
            throw new IllegalActionException("No seat " + c.seat());
        }
        if (seats[c.seat()] != null) {
            throw new IllegalActionException("Seat " + c.seat() + " is taken");
        }
        if (findSeat(c.playerId()) >= 0) {
            throw new IllegalActionException("Already seated at this table");
        }
        if (c.stack() <= 0) {
            throw new IllegalActionException("Buy-in must be positive");
        }
        seats[c.seat()] = new SeatData(c.playerId(), c.name(), c.stack());
        chipsOnTable += c.stack();
        events.add(new PlayerSatDown(c.seat(), c.playerId(), c.name(), c.stack()));
    }

    private void standUp(StandUp c, List<TableEvent> events) {
        int seat = requireSeat(c.playerId());
        if (hand != null && hand.players.containsKey(seat)) {
            throw new IllegalActionException("Can't leave until this hand ends; sit out instead");
        }
        SeatData s = seats[seat];
        seats[seat] = null;
        chipsOnTable -= s.stack;
        events.add(new PlayerStoodUp(seat, s.playerId, s.stack));
    }

    private void setSittingOut(String playerId, boolean out, List<TableEvent> events) {
        int seat = requireSeat(playerId);
        if (seats[seat].sittingOut == out) {
            return;
        }
        seats[seat].sittingOut = out;
        events.add(out ? new PlayerSatOut(seat) : new PlayerSatIn(seat));
    }

    // ---------------------------------------------------------------------------------------
    // Starting a hand
    // ---------------------------------------------------------------------------------------

    private void startHand(StartHand c, List<TableEvent> events) {
        if (hand != null) {
            throw new IllegalActionException("A hand is already running");
        }
        if (playersReadyForHand() < 2) {
            throw new IllegalActionException("Need at least two players with chips");
        }
        if (c.deck().size() != Deck.SIZE || new HashSet<>(c.deck()).size() != Deck.SIZE) {
            throw new IllegalActionException("Deck must hold 52 different cards");
        }

        showable.clear();
        handNumber++;
        buttonSeat = nextReadySeat(buttonSeat);
        List<Integer> order = new ArrayList<>(); // left of the button first, button last
        for (int seat = nextReadySeat(buttonSeat); ; seat = nextReadySeat(seat)) {
            order.add(seat);
            if (seat == buttonSeat) {
                break;
            }
        }
        hand = new Hand(c.deck(), order);
        for (int seat : order) {
            hand.players.put(seat, new HandSeat());
        }
        events.add(new HandStarted(handNumber, buttonSeat, List.copyOf(order)));

        if (config.ante() > 0) {
            for (int seat : order) {
                post(seat, config.ante(), ForcedBet.ANTE, false, events);
            }
        }
        boolean headsUp = order.size() == 2;
        int smallBlindSeat = headsUp ? buttonSeat : order.get(0);
        int bigBlindSeat = headsUp ? order.get(0) : order.get(1);
        post(smallBlindSeat, config.smallBlind(), ForcedBet.SMALL_BLIND, true, events);
        post(bigBlindSeat, config.bigBlind(), ForcedBet.BIG_BLIND, true, events);
        hand.currentBet = config.bigBlind();
        hand.lastRaiseSize = config.bigBlind();

        for (int round = 0; round < 2; round++) {
            for (int seat : order) {
                hand.players.get(seat).hole.add(hand.draw());
            }
        }
        for (int seat : order) {
            events.add(new HoleCardsDealt(seat, List.copyOf(hand.players.get(seat).hole)));
        }

        progress(bigBlindSeat, events);
    }

    /** Posts an ante or blind (or the whole stack if it is short). */
    private void post(int seat, long amount, ForcedBet type, boolean live, List<TableEvent> events) {
        SeatData s = seats[seat];
        HandSeat hs = hand.players.get(seat);
        long paid = Math.min(amount, s.stack);
        if (paid == 0) {
            return;
        }
        s.stack -= paid;
        hs.committed += paid;
        if (live) {
            hs.streetBet += paid;
        }
        if (s.stack == 0) {
            hs.status = PlayerStatus.ALL_IN;
        }
        events.add(new ForcedBetPosted(seat, type, paid, s.stack == 0));
    }

    // ---------------------------------------------------------------------------------------
    // Betting
    // ---------------------------------------------------------------------------------------

    private void timeout(Timeout c, List<TableEvent> events) {
        int seat = requireTurn(c.playerId());
        ActionType type = legal(seat).canCheck() ? ActionType.CHECK : ActionType.FOLD;
        act(c.playerId(), type, 0, events);
    }

    private LegalActions legal(int seat) {
        HandSeat hs = hand.players.get(seat);
        long stack = seats[seat].stack;
        long toCall = Math.max(0, hand.currentBet - hs.streetBet);
        long callAmount = Math.min(toCall, stack);
        boolean reopened = !hs.acted || hand.fullRaises > hs.actedAtRaise;
        boolean canRaise = reopened && stack > toCall;
        long maxRaiseTo = hs.streetBet + stack;
        long fullMin = hand.currentBet == 0 ? config.bigBlind() : hand.currentBet + hand.lastRaiseSize;
        long minRaiseTo = canRaise ? Math.min(fullMin, maxRaiseTo) : 0;
        return new LegalActions(seat, toCall == 0, callAmount, canRaise, minRaiseTo,
                canRaise ? maxRaiseTo : 0);
    }

    private void act(String playerId, ActionType type, long amount, List<TableEvent> events) {
        int seat = requireTurn(playerId);
        LegalActions legal = legal(seat);
        SeatData s = seats[seat];
        HandSeat hs = hand.players.get(seat);

        if (type == ActionType.ALL_IN) {
            long toCall = hand.currentBet - hs.streetBet;
            if (s.stack <= toCall) {
                type = ActionType.CALL; // an all-in that is only a call
            } else if (!legal.canRaise()) {
                throw new IllegalActionException("You can't raise now; call or fold");
            } else {
                type = hand.currentBet == 0 ? ActionType.BET : ActionType.RAISE;
                amount = legal.maxRaiseTo();
            }
        }

        long added;
        switch (type) {
            case FOLD -> {
                hs.status = PlayerStatus.FOLDED;
                added = 0;
            }
            case CHECK -> {
                if (!legal.canCheck()) {
                    throw new IllegalActionException("Can't check facing a bet of " + hand.currentBet);
                }
                added = 0;
            }
            case CALL -> {
                if (legal.callAmount() == 0) {
                    throw new IllegalActionException("Nothing to call; check instead");
                }
                added = legal.callAmount();
            }
            case BET, RAISE -> {
                type = hand.currentBet == 0 ? ActionType.BET : ActionType.RAISE;
                if (!legal.canRaise()) {
                    throw new IllegalActionException("You can't raise now");
                }
                if (amount < legal.minRaiseTo() || amount > legal.maxRaiseTo()) {
                    throw new IllegalActionException("Raise to between " + legal.minRaiseTo()
                            + " and " + legal.maxRaiseTo());
                }
                long raiseSize = amount - hand.currentBet;
                if (raiseSize >= hand.lastRaiseSize) {
                    hand.lastRaiseSize = raiseSize;
                    hand.fullRaises++;
                }
                hand.currentBet = amount;
                hand.lastAggressor = seat;
                hand.raises[hand.street.ordinal()]++;
                hand.aggressors[hand.street.ordinal()] = seat;
                added = amount - hs.streetBet;
            }
            default -> throw new IllegalStateException("Unhandled action " + type);
        }

        if (added > 0) {
            s.stack -= added;
            hs.streetBet += added;
            hs.committed += added;
        }
        ActionType reported = type;
        if (s.stack == 0 && added > 0) {
            hs.status = PlayerStatus.ALL_IN;
            reported = ActionType.ALL_IN;
        }
        hs.acted = true;
        hs.actedAtRaise = hand.fullRaises;
        hand.toAct = -1;
        events.add(new ActionTaken(seat, reported, added, hs.streetBet, s.stack));

        progress(seat, events);
    }

    /**
     * Moves the hand on after {@code lastSeat} acted (or posted the big blind): next player to
     * act, next street, or the end of the hand.
     */
    private void progress(int lastSeat, List<TableEvent> events) {
        while (true) {
            if (liveSeats().size() == 1) {
                returnUncalledBet(events);
                awardToLastPlayer(events);
                return;
            }
            int next = nextToAct(lastSeat);
            if (next >= 0) {
                hand.toAct = next;
                events.add(new ActionRequired(legal(next)));
                return;
            }
            returnUncalledBet(events);
            for (HandSeat hs : hand.players.values()) {
                hs.streetBet = 0;
                hs.acted = false;
                hs.actedAtRaise = -1;
            }
            if (hand.street == BettingRound.RIVER) {
                showdown(events);
                return;
            }
            hand.currentBet = 0;
            hand.lastRaiseSize = config.bigBlind();
            hand.fullRaises = 0;
            hand.lastAggressor = -1;
            hand.street = hand.street.next();
            hand.committedBefore[hand.street.ordinal()] = committed();
            hand.draw(); // burn
            int count = hand.street == BettingRound.FLOP ? 3 : 1;
            List<Card> dealt = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                dealt.add(hand.draw());
            }
            hand.board.addAll(dealt);
            events.add(new StreetDealt(hand.street, dealt, List.copyOf(hand.board)));
            lastSeat = buttonSeat;
        }
    }

    /** The next seat after {@code afterSeat} that still has to act this street, or -1. */
    private int nextToAct(int afterSeat) {
        List<Integer> canBet = new ArrayList<>();
        for (int seat : hand.order) {
            if (hand.players.get(seat).status == PlayerStatus.ACTIVE) {
                canBet.add(seat);
            }
        }
        if (canBet.isEmpty()) {
            return -1;
        }
        // A lone player who can still bet has nobody to bet against once their bet is matched.
        if (canBet.size() == 1 && hand.players.get(canBet.get(0)).streetBet >= hand.currentBet) {
            return -1;
        }
        int n = seats.length;
        for (int step = 1; step <= n; step++) {
            int seat = (afterSeat + step) % n;
            HandSeat hs = hand.players.get(seat);
            if (hs != null && hs.status == PlayerStatus.ACTIVE
                    && (!hs.acted || hs.streetBet < hand.currentBet)) {
                return seat;
            }
        }
        return -1;
    }

    private void returnUncalledBet(List<TableEvent> events) {
        int top = -1;
        long topBet = 0;
        long second = 0;
        for (Map.Entry<Integer, HandSeat> e : hand.players.entrySet()) {
            long bet = e.getValue().streetBet;
            if (bet > topBet) {
                second = topBet;
                topBet = bet;
                top = e.getKey();
            } else if (bet > second) {
                second = bet;
            }
        }
        long excess = topBet - second;
        if (top < 0 || excess <= 0) {
            return;
        }
        HandSeat hs = hand.players.get(top);
        hs.streetBet -= excess;
        hs.committed -= excess;
        seats[top].stack += excess;
        if (hs.status == PlayerStatus.ALL_IN) {
            hs.status = PlayerStatus.ACTIVE;
        }
        hand.currentBet = second;
        events.add(new UncalledBetReturned(top, excess));
    }

    // ---------------------------------------------------------------------------------------
    // Ending a hand
    // ---------------------------------------------------------------------------------------

    private void awardToLastPlayer(List<TableEvent> events) {
        int winner = liveSeats().iterator().next();
        long total = hand.players.values().stream().mapToLong(p -> p.committed).sum();
        if (total > 0) {
            seats[winner].stack += total;
            events.add(new PotAwarded(0, total, List.of(winner), Map.of(winner, total)));
        }
        Map<Integer, List<Card>> hidden = Map.of(winner, List.copyOf(hand.players.get(winner).hole));
        endHand(events, hidden);
    }

    private void showdown(List<TableEvent> events) {
        hand.street = BettingRound.SHOWDOWN;
        hand.toAct = -1;
        Set<Integer> live = liveSeats();

        int first = hand.lastAggressor >= 0 && live.contains(hand.lastAggressor)
                ? hand.lastAggressor
                : nextLiveSeat(buttonSeat, live);
        Map<Integer, Long> committed = new TreeMap<>();
        hand.players.forEach((s, hs) -> committed.put(s, hs.committed));
        List<Pots.Pot> pots = Pots.build(committed, live);
        boolean anyoneAllIn = live.stream().anyMatch(s -> hand.players.get(s).status == PlayerStatus.ALL_IN);

        Map<Integer, EvaluatedHand> evaluated = new HashMap<>();
        Map<Integer, List<Card>> mucked = new LinkedHashMap<>();
        // The best hand shown so far for each pot that more than one player can win.
        Map<Integer, EvaluatedHand> bestShown = new HashMap<>();
        int seat = first;
        do {
            HandSeat hs = hand.players.get(seat);
            List<Card> seven = new ArrayList<>(hs.hole);
            seven.addAll(hand.board);
            EvaluatedHand best = HandEvaluator.evaluate(seven);
            evaluated.put(seat, best);
            boolean couldWin = false;
            for (int i = 0; i < pots.size(); i++) {
                List<Integer> eligible = pots.get(i).eligibleSeats();
                if (eligible.size() < 2 || !eligible.contains(seat)) {
                    continue;
                }
                EvaluatedHand shown = bestShown.get(i);
                if (shown == null || !shown.beats(best)) {
                    couldWin = true;
                }
            }
            if (anyoneAllIn || couldWin) {
                for (int i = 0; i < pots.size(); i++) {
                    if (pots.get(i).eligibleSeats().contains(seat)) {
                        bestShown.merge(i, best, (a, b) -> b.beats(a) ? b : a);
                    }
                }
                events.add(new HandShown(seat, List.copyOf(hs.hole), best));
            } else {
                mucked.put(seat, List.copyOf(hs.hole));
                events.add(new HandMucked(seat));
            }
            seat = nextLiveSeat(seat, live);
        } while (seat != first);

        for (int i = 0; i < pots.size(); i++) {
            Pots.Pot pot = pots.get(i);
            List<Integer> winners = new ArrayList<>();
            EvaluatedHand best = null;
            for (int s : hand.order) { // left of the button first: odd chips go in this order
                if (!pot.eligibleSeats().contains(s)) {
                    continue;
                }
                EvaluatedHand h = evaluated.get(s);
                if (best == null || h.beats(best)) {
                    best = h;
                    winners.clear();
                    winners.add(s);
                } else if (h.ties(best)) {
                    winners.add(s);
                }
            }
            long share = pot.amount() / winners.size();
            long oddChips = pot.amount() % winners.size();
            Map<Integer, Long> winnings = new LinkedHashMap<>();
            for (int w = 0; w < winners.size(); w++) {
                long won = share + (w < oddChips ? 1 : 0);
                seats[winners.get(w)].stack += won;
                winnings.put(winners.get(w), won);
            }
            events.add(new PotAwarded(i, pot.amount(), pot.eligibleSeats(), winnings));
        }
        endHand(events, mucked);
    }

    /** Ends the hand; {@code hidden} are the cards of players still in it that nobody saw. */
    private void endHand(List<TableEvent> events, Map<Integer, List<Card>> hidden) {
        Map<Integer, Long> stacks = new TreeMap<>();
        for (int seat : hand.order) {
            stacks.put(seat, seats[seat].stack);
        }
        List<Card> board = List.copyOf(hand.board);
        hidden.forEach((seat, cards) -> showable.put(seat, new Showable(seats[seat].playerId, cards, board)));
        hand = null;
        events.add(new HandEnded(handNumber, stacks));
    }

    private void showCards(ShowCards c, List<TableEvent> events) {
        int seat = requireSeat(c.playerId());
        if (!canShowCards(c.playerId())) {
            throw new IllegalActionException(hand != null
                    ? "You can show your cards only after the hand ends"
                    : "You have no hidden cards to show from the last hand");
        }
        Showable s = showable.remove(seat);
        EvaluatedHand best = null;
        if (s.cards().size() + s.board().size() >= HandEvaluator.MIN_CARDS) {
            List<Card> all = new ArrayList<>(s.cards());
            all.addAll(s.board());
            best = HandEvaluator.evaluate(all);
        }
        events.add(new CardsShown(handNumber, seat, s.cards(), best));
    }

    // ---------------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------------

    private Set<Integer> liveSeats() {
        Set<Integer> live = new TreeSet<>();
        hand.players.forEach((seat, hs) -> {
            if (hs.status != PlayerStatus.FOLDED) {
                live.add(seat);
            }
        });
        return live;
    }

    private int nextLiveSeat(int afterSeat, Set<Integer> live) {
        for (int step = 1; step <= seats.length; step++) {
            int seat = (afterSeat + step) % seats.length;
            if (live.contains(seat)) {
                return seat;
            }
        }
        throw new IllegalStateException("No live seat");
    }

    /** The next seat clockwise after {@code afterSeat} that can be dealt in. */
    private int nextReadySeat(int afterSeat) {
        for (int step = 1; step <= seats.length; step++) {
            int seat = Math.floorMod(afterSeat + step, seats.length);
            SeatData s = seats[seat];
            if (s != null && !s.sittingOut && s.stack > 0) {
                return seat;
            }
        }
        throw new IllegalStateException("No player ready");
    }

    private int findSeat(String playerId) {
        for (int i = 0; i < seats.length; i++) {
            if (seats[i] != null && seats[i].playerId.equals(playerId)) {
                return i;
            }
        }
        return -1;
    }

    private int requireSeat(String playerId) {
        int seat = findSeat(playerId);
        if (seat < 0) {
            throw new IllegalActionException("Not seated at this table");
        }
        return seat;
    }

    private int requireTurn(String playerId) {
        int seat = requireSeat(playerId);
        if (hand == null || hand.toAct != seat) {
            throw new IllegalActionException("It's not your turn");
        }
        return seat;
    }

    private void checkChipsConserved() {
        long total = 0;
        for (SeatData s : seats) {
            if (s != null) {
                total += s.stack;
            }
        }
        if (hand != null) {
            for (HandSeat hs : hand.players.values()) {
                total += hs.committed;
            }
        }
        if (total != chipsOnTable) {
            throw new IllegalStateException(
                    "Chips not conserved: table holds " + total + ", expected " + chipsOnTable);
        }
    }

    /** Cards a player kept hidden in the hand that just ended, with that hand's board. */
    private record Showable(String playerId, List<Card> cards, List<Card> board) {}

    private static final class SeatData {
        final String playerId;
        final String name;
        long stack;
        boolean sittingOut;

        SeatData(String playerId, String name, long stack) {
            this.playerId = playerId;
            this.name = name;
            this.stack = stack;
        }
    }

    /** One player's part in the running hand. Their stack stays in {@link SeatData}. */
    private static final class HandSeat {
        final List<Card> hole = new ArrayList<>(2);
        PlayerStatus status = PlayerStatus.ACTIVE;
        long streetBet;
        long committed;
        boolean acted;
        int actedAtRaise = -1;
    }

    private static final class Hand {
        final List<Card> deck;
        int nextCard;
        final List<Integer> order;
        final Map<Integer, HandSeat> players = new LinkedHashMap<>();
        final List<Card> board = new ArrayList<>(5);
        BettingRound street = BettingRound.PRE_FLOP;
        int toAct = -1;
        long currentBet;
        long lastRaiseSize;
        int fullRaises;
        int lastAggressor = -1;
        /** Per street (pre-flop to river): bets and raises, the last seat to bet or raise (or -1), and
         * the chips in the pot when the street began. For the bots' view of the hand so far. */
        final int[] raises = new int[4];
        final int[] aggressors = {-1, -1, -1, -1};
        final long[] committedBefore = new long[4];

        Hand(List<Card> deck, List<Integer> order) {
            this.deck = deck;
            this.order = List.copyOf(order);
        }

        Card draw() {
            return deck.get(nextCard++);
        }
    }
}
