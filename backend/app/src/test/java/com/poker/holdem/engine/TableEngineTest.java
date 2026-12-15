package com.poker.holdem.engine;

import static com.poker.holdem.model.ActionType.ALL_IN;
import static com.poker.holdem.model.ActionType.BET;
import static com.poker.holdem.model.ActionType.CALL;
import static com.poker.holdem.model.ActionType.CHECK;
import static com.poker.holdem.model.ActionType.FOLD;
import static com.poker.holdem.model.ActionType.RAISE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.poker.holdem.engine.Command.Act;
import com.poker.holdem.engine.Command.ShowCards;
import com.poker.holdem.engine.Command.SitDown;
import com.poker.holdem.engine.Command.SitOut;
import com.poker.holdem.engine.Command.StandUp;
import com.poker.holdem.engine.Command.StartHand;
import com.poker.holdem.engine.Command.Timeout;
import com.poker.holdem.engine.TableEvent.ActionTaken;
import com.poker.holdem.engine.TableEvent.CardsShown;
import com.poker.holdem.engine.TableEvent.HandEnded;
import com.poker.holdem.engine.TableEvent.HandMucked;
import com.poker.holdem.engine.TableEvent.HandShown;
import com.poker.holdem.engine.TableEvent.HandStarted;
import com.poker.holdem.engine.TableEvent.HoleCardsDealt;
import com.poker.holdem.engine.TableEvent.PotAwarded;
import com.poker.holdem.engine.TableEvent.StreetDealt;
import com.poker.holdem.engine.TableEvent.UncalledBetReturned;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.model.BettingRound;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.Deck;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TableEngineTest {

    private static final TableConfig BLINDS_5_10 = new TableConfig(5, 10, 0, 6);

    private TableEngine engine;
    private final List<TableEvent> events = new ArrayList<>();

    /** Seats p0, p1, ... in seats 0, 1, ... The first hand's button is seat 0. */
    private void seat(TableConfig config, long... stacks) {
        engine = new TableEngine(config);
        for (int i = 0; i < stacks.length; i++) {
            run(new SitDown("p" + i, "Player " + i, i, stacks[i]));
        }
    }

    private List<TableEvent> run(Command c) {
        List<TableEvent> out = engine.apply(c);
        events.addAll(out);
        return out;
    }

    private void act(int player, ActionType type) {
        run(new Act("p" + player, type, 0));
    }

    private void raiseTo(int player, ActionType type, long to) {
        run(new Act("p" + player, type, to));
    }

    /**
     * A deck that deals {@code holes} (one per seat in the hand, starting left of the button) and
     * then the five {@code board} cards. Any card not named follows in the standard order.
     */
    private static List<Card> deck(List<String> holes, String board) {
        List<Card> top = new ArrayList<>();
        for (int round = 0; round < 2; round++) {
            for (String h : holes) {
                top.add(Card.fromCode(h.substring(round * 2, round * 2 + 2)));
            }
        }
        List<Card> b = Card.fromCodes(board);
        List<Card> rest = new ArrayList<>();
        Deck d = new Deck();
        while (d.remaining() > 0) {
            Card c = d.deal();
            if (!top.contains(c) && !b.contains(c)) {
                rest.add(c);
            }
        }
        List<Card> deck = new ArrayList<>(top);
        deck.add(rest.removeFirst()); // burn
        deck.addAll(b.subList(0, 3));
        deck.add(rest.removeFirst());
        deck.add(b.get(3));
        deck.add(rest.removeFirst());
        deck.add(b.get(4));
        deck.addAll(rest);
        return deck;
    }

    private void start(List<String> holes, String board) {
        run(new StartHand(deck(holes, board)));
    }

    private long stack(int seat) {
        return engine.view(null).seats().stream().filter(s -> s.seat() == seat).findFirst().orElseThrow().stack();
    }

    private <T extends TableEvent> List<T> eventsOf(Class<T> type) {
        return events.stream().filter(type::isInstance).map(type::cast).toList();
    }

    private String toAct() {
        return engine.playerToAct().orElse("nobody");
    }

    // ---------------------------------------------------------------------------------------

    @Test
    void headsUpButtonPostsSmallBlindActsFirstPreflopAndLastAfter() {
        seat(BLINDS_5_10, 1000, 1000);
        start(List.of("2c3d", "4h5s"), "9c9dKhQs2h");

        HandStarted started = eventsOf(HandStarted.class).getFirst();
        assertEquals(0, started.buttonSeat());
        assertEquals(995, stack(0), "button posts the small blind");
        assertEquals(990, stack(1));
        assertEquals("p0", toAct(), "button acts first before the flop");

        act(0, CALL);
        assertEquals("p1", toAct(), "big blind has the option");
        act(1, CHECK);
        assertEquals(BettingRound.FLOP, engine.view(null).street());
        assertEquals("p1", toAct(), "big blind acts first after the flop");
    }

    @Test
    void threeHandedOrderAndBigBlindOption() {
        seat(BLINDS_5_10, 1000, 1000, 1000);
        start(List.of("2c3d", "4h5s", "6c7c"), "9c9dKhQs2h");

        assertEquals("p0", toAct(), "three-handed, the button is first to act");
        act(0, CALL);
        act(1, CALL);
        LegalActions bb = engine.legalActions("p2").orElseThrow();
        assertTrue(bb.canCheck());
        assertTrue(bb.canRaise());
        assertEquals(20, bb.minRaiseTo());
        act(2, CHECK);

        assertEquals(BettingRound.FLOP, engine.view(null).street());
        assertEquals(30, engine.view(null).potTotal());
        assertEquals("p1", toAct(), "small blind is first after the flop");
    }

    @Test
    void minimumRaiseIsTheLastFullRaise() {
        seat(BLINDS_5_10, 1000, 1000, 1000);
        start(List.of("2c3d", "4h5s", "6c7c"), "9c9dKhQs2h");

        assertThrows(IllegalActionException.class, () -> raiseTo(0, RAISE, 15));
        raiseTo(0, RAISE, 40); // a raise of 30
        assertEquals(70, engine.legalActions("p1").orElseThrow().minRaiseTo());
        assertThrows(IllegalActionException.class, () -> raiseTo(1, RAISE, 69));
        raiseTo(1, RAISE, 70);
        assertEquals(100, engine.legalActions("p2").orElseThrow().minRaiseTo());
    }

    @Test
    void shortAllInRaiseDoesNotReopenBetting() {
        seat(BLINDS_5_10, 1000, 1000, 150);
        start(List.of("2c3d", "4h5s", "6c7c"), "9c9dKhQs2h");

        raiseTo(0, RAISE, 100); // full raise of 90
        act(1, CALL);
        act(2, ALL_IN); // to 150: only 50 more, less than a full raise

        LegalActions button = engine.legalActions("p0").orElseThrow();
        assertEquals(50, button.callAmount());
        assertFalse(button.canRaise(), "players who already acted may only call or fold");
        assertThrows(IllegalActionException.class, () -> raiseTo(0, RAISE, 300));
        act(0, CALL);
        assertFalse(engine.legalActions("p1").orElseThrow().canRaise());
        act(1, CALL);
        assertEquals(BettingRound.FLOP, engine.view(null).street());
    }

    @Test
    void sidePotsGoToTheBestHandEachPlayerCanWin() {
        seat(BLINDS_5_10, 1000, 100, 300);
        // order left of button: p1 (100), p2 (300), p0 (1000)
        start(List.of("AcAd", "KcKd", "QcQd"), "2h7s9cJh3d");

        act(0, ALL_IN);
        act(1, ALL_IN);
        act(2, ALL_IN);

        assertEquals(List.of(new UncalledBetReturned(0, 700)), eventsOf(UncalledBetReturned.class));
        assertEquals(3, eventsOf(StreetDealt.class).size(), "board runs out with no betting");
        List<PotAwarded> pots = eventsOf(PotAwarded.class);
        assertEquals(new PotAwarded(0, 300, List.of(0, 1, 2), Map.of(1, 300L)), pots.get(0));
        assertEquals(new PotAwarded(1, 400, List.of(0, 2), Map.of(2, 400L)), pots.get(1));
        assertEquals(700, stack(0));
        assertEquals(300, stack(1));
        assertEquals(400, stack(2));
        assertFalse(engine.isHandRunning());
    }

    @Test
    void splitPotOddChipGoesLeftOfTheButton() {
        seat(BLINDS_5_10, 1000, 1000, 1000);
        start(List.of("2c3d", "4h5s", "6c7d"), "AsKsQsJsTs"); // the board plays

        act(0, CALL);
        act(1, FOLD); // 5 dead chips make the pot odd
        act(2, CHECK);
        for (int street = 0; street < 3; street++) {
            act(2, CHECK);
            act(0, CHECK);
        }

        PotAwarded pot = eventsOf(PotAwarded.class).getFirst();
        assertEquals(25, pot.amount());
        assertEquals(Map.of(2, 13L, 0, 12L), pot.winnings());
        assertEquals(List.of(2, 0), pot.winnings().keySet().stream().toList());
        assertEquals(1002, stack(0));
        assertEquals(995, stack(1));
        assertEquals(1003, stack(2));
    }

    @Test
    void uncalledBetReturnsWhenEveryoneFolds() {
        seat(BLINDS_5_10, 1000, 1000);
        start(List.of("2c3d", "4h5s"), "9c9dKhQs2h");

        raiseTo(0, RAISE, 30);
        act(1, FOLD);

        assertEquals(List.of(new UncalledBetReturned(0, 20)), eventsOf(UncalledBetReturned.class));
        assertEquals(new PotAwarded(0, 20, List.of(0), Map.of(0, 20L)), eventsOf(PotAwarded.class).getFirst());
        assertEquals(1010, stack(0));
        assertEquals(990, stack(1));
        assertTrue(eventsOf(HandShown.class).isEmpty(), "no showdown when everyone folds");
    }

    @Test
    void shortBigBlindPostsWhatItHasAndTheRestIsReturned() {
        seat(BLINDS_5_10, 1000, 4);
        start(List.of("2c7d", "AcAd"), "9c9dKhQs2h"); // p1 (big blind) first, then the button

        LegalActions button = engine.legalActions("p0").orElseThrow();
        assertEquals(5, button.callAmount(), "the amount to call is still the full big blind");
        act(0, CALL);

        assertEquals(List.of(new UncalledBetReturned(0, 6)), eventsOf(UncalledBetReturned.class));
        assertEquals(1004, stack(0)); // aces win the 8-chip pot
        assertEquals(0, stack(1));
    }

    @Test
    void showdownStartsWithTheLastRiverAggressor() {
        seat(BLINDS_5_10, 1000, 1000, 1000);
        start(List.of("2c3d", "4h5s", "6c7d"), "AsKsQs8h9h");

        act(0, CALL);
        act(1, CALL);
        act(2, CHECK);
        for (int street = 0; street < 2; street++) {
            act(1, CHECK);
            act(2, CHECK);
            act(0, CHECK);
        }
        act(1, CHECK);
        raiseTo(2, BET, 20);
        act(0, CALL);
        act(1, CALL);

        assertEquals(List.of(2, 0, 1), eventsOf(HandShown.class).stream().map(HandShown::seat).toList());
    }

    private List<Integer> shownSeats() {
        return eventsOf(HandShown.class).stream().map(HandShown::seat).toList();
    }

    private List<Integer> muckedSeats() {
        return eventsOf(HandMucked.class).stream().map(HandMucked::seat).toList();
    }

    /** Three players check every street to the river, where p2 bets 20 and both others call. */
    private void playToShowdownWithRiverBetBySeat2() {
        act(0, CALL);
        act(1, CALL);
        act(2, CHECK);
        for (int street = 0; street < 2; street++) {
            act(1, CHECK);
            act(2, CHECK);
            act(0, CHECK);
        }
        act(1, CHECK);
        raiseTo(2, BET, 20);
        act(0, CALL);
        act(1, CALL);
    }

    @Test
    void playersWhoCannotWinMuckAtShowdown() {
        seat(BLINDS_5_10, 1000, 1000, 1000);
        // Seats 1, 2, 0: p2 has trip aces, p0 trip kings, p1 nothing.
        start(List.of("2c3d", "AhAd", "KhKd"), "AsKs7c8h4d");
        playToShowdownWithRiverBetBySeat2();

        assertEquals(List.of(2), shownSeats(), "the river bettor shows first");
        assertEquals(List.of(0, 1), muckedSeats(), "beaten hands are mucked, in showdown order");
        HandEnded ended = eventsOf(HandEnded.class).getFirst();
        assertEquals(1060, ended.stacks().get(2));
        for (HandMucked m : eventsOf(HandMucked.class)) {
            assertEquals(OptionalInt.empty(), m.privateToSeat(), "everyone learns who mucked, not the cards");
        }
    }

    @Test
    void laterPlayerShowsWhenTheyBeatOrTieWhatWasShown() {
        seat(BLINDS_5_10, 1000, 1000, 1000);
        // Nobody bets: showdown starts left of the button with p1 (nothing), then p2 (aces) shows
        // because it beats p1, then p0 (kings, beaten by the aces) mucks.
        start(List.of("2c3d", "AhAd", "KhKd"), "AsKs7c8h4d");
        act(0, CALL);
        act(1, CALL);
        act(2, CHECK);
        for (int street = 0; street < 3; street++) {
            act(1, CHECK);
            act(2, CHECK);
            act(0, CHECK);
        }

        assertEquals(List.of(1, 2), shownSeats());
        assertEquals(List.of(0), muckedSeats());
    }

    @Test
    void everyoneShowsWhenSomeoneIsAllIn() {
        seat(BLINDS_5_10, 1000, 1000);
        start(List.of("AhAd", "2c7d"), "AsKs8c9h4d"); // p1 (big blind) aces, p0 (button) junk
        act(0, ALL_IN);
        act(1, CALL);

        assertEquals(2, shownSeats().size(), "both hands are turned up");
        assertTrue(muckedSeats().isEmpty());
        assertFalse(engine.canShowCards("p0"), "nothing left hidden to show");
    }

    @Test
    void muckedHandCanBeShownAfterTheHandUntilTheNextStarts() {
        seat(BLINDS_5_10, 1000, 1000, 1000);
        start(List.of("2c3d", "AhAd", "KhKd"), "AsKs7c8h4d");
        playToShowdownWithRiverBetBySeat2();

        assertTrue(engine.canShowCards("p0"));
        assertTrue(engine.canShowCards("p1"));
        assertFalse(engine.canShowCards("p2"), "already shown");
        assertTrue(engine.view("p0").canShowCards());
        assertFalse(engine.view(null).canShowCards());

        run(new ShowCards("p0"));
        CardsShown shown = eventsOf(CardsShown.class).getFirst();
        assertEquals(new CardsShown(1, 0, Card.fromCodes("KhKd"), shown.hand()), shown);
        assertEquals(com.poker.holdem.model.HandRank.THREE_OF_A_KIND, shown.hand().rank());
        assertThrows(IllegalActionException.class, () -> run(new ShowCards("p0")), "only once");
        assertThrows(IllegalActionException.class, () -> run(new ShowCards("p2")), "nothing hidden");

        start(List.of("2c3d", "AhAd", "KhKd"), "AsKs7c8h4d");
        assertFalse(engine.canShowCards("p1"), "too late once the next hand starts");
        assertThrows(IllegalActionException.class, () -> run(new ShowCards("p1")));
    }

    @Test
    void winnerWithoutShowdownMayShowAndFoldedPlayersMayNot() {
        seat(BLINDS_5_10, 1000, 1000);
        start(List.of("2c3d", "AhKh"), "9c9dKsQs2h"); // p1 2c3d, p0 (button) AhKh
        assertThrows(IllegalActionException.class, () -> run(new ShowCards("p0")), "not during a hand");
        raiseTo(0, RAISE, 30);
        act(1, FOLD);

        assertFalse(engine.canShowCards("p1"), "folded");
        assertThrows(IllegalActionException.class, () -> run(new ShowCards("p1")));
        assertTrue(engine.canShowCards("p0"));
        run(new ShowCards("p0"));
        CardsShown shown = eventsOf(CardsShown.class).getFirst();
        assertEquals(0, shown.seat());
        assertEquals(Card.fromCodes("AhKh"), shown.cards());
        assertEquals(null, shown.hand(), "no board was dealt, so no hand to name");
    }

    @Test
    void anotherPlayerInTheSeatCannotShowTheLeaversCards() {
        seat(BLINDS_5_10, 1000, 1000, 1000);
        start(List.of("2c3d", "4h5s", "6c7d"), "AsKsQs8h9h");
        act(0, FOLD);
        act(1, FOLD); // p2 wins the blinds
        run(new StandUp("p2"));
        run(new SitDown("p9", "Player 9", 2, 1000));
        assertFalse(engine.canShowCards("p9"));
    }

    @Test
    void illegalCommandsChangeNothing() {
        seat(BLINDS_5_10, 1000, 1000, 1000);
        start(List.of("2c3d", "4h5s", "6c7d"), "AsKsQs8h9h");
        TableView before = engine.view("p0");

        assertThrows(IllegalActionException.class, () -> act(1, CALL), "out of turn");
        assertThrows(IllegalActionException.class, () -> act(0, CHECK), "check facing the big blind");
        assertThrows(IllegalActionException.class, () -> raiseTo(0, RAISE, 15), "below the minimum raise");
        assertThrows(IllegalActionException.class, () -> raiseTo(0, RAISE, 5000), "more than the stack");
        assertThrows(IllegalActionException.class, () -> run(new StandUp("p0")), "leave mid-hand");
        assertThrows(IllegalActionException.class,
                () -> start(List.of("2c3d", "4h5s", "6c7d"), "AsKsQs8h9h"), "second hand");

        assertEquals(before, engine.view("p0"));
    }

    @Test
    void timeoutChecksWhenPossibleOtherwiseFolds() {
        seat(BLINDS_5_10, 1000, 1000);
        start(List.of("2c3d", "4h5s"), "9c9dKhQs2h");

        run(new Timeout("p0")); // facing the big blind: fold
        assertEquals(FOLD, eventsOf(ActionTaken.class).getLast().type());

        start(List.of("2c3d", "4h5s"), "9c9dKhQs2h"); // button moves to seat 1
        act(1, CALL);
        run(new Timeout("p0")); // big blind can check
        assertEquals(CHECK, eventsOf(ActionTaken.class).getLast().type());
    }

    @Test
    void holeCardsArePrivate() {
        seat(BLINDS_5_10, 1000, 1000, 1000);
        start(List.of("2c3d", "4h5s", "6c7d"), "AsKsQs8h9h");

        for (HoleCardsDealt dealt : eventsOf(HoleCardsDealt.class)) {
            assertEquals(OptionalInt.of(dealt.seat()), dealt.privateToSeat());
        }
        TableView view = engine.view("p1");
        for (TableView.SeatView s : view.seats()) {
            assertEquals(s.seat() == 1 ? 2 : 0, s.holeCards().size());
        }
        assertEquals(Card.fromCodes("2c3d"), view.seats().get(1).holeCards());
    }

    @Test
    void buttonMovesAndSkipsPlayersSittingOutOrBusted() {
        seat(BLINDS_5_10, 1000, 1000, 1000, 1000);
        run(new SitOut("p2"));
        start(List.of("2c3d", "4h5s", "6c7d"), "AsKsQs8h9h");
        assertEquals(List.of(1, 3, 0), eventsOf(HandStarted.class).getLast().seats());
        foldToBigBlind();

        start(List.of("2c3d", "4h5s", "6c7d"), "AsKsQs8h9h");
        assertEquals(1, eventsOf(HandStarted.class).getLast().buttonSeat());
        assertEquals(List.of(3, 0, 1), eventsOf(HandStarted.class).getLast().seats());
    }

    @Test
    void antesAreDeadMoney() {
        seat(new TableConfig(5, 10, 1, 6), 1000, 1000, 1000);
        start(List.of("2c3d", "4h5s", "6c7d"), "AsKsQs8h9h");

        assertEquals(18, engine.view(null).potTotal());
        assertEquals(10, engine.view(null).currentBet());
        assertEquals(10, engine.legalActions("p0").orElseThrow().callAmount());
    }

    @Test
    void handEndsWithEveryStack() {
        seat(BLINDS_5_10, 1000, 1000);
        start(List.of("2c3d", "4h5s"), "9c9dKhQs2h");
        act(0, FOLD);
        assertEquals(new HandEnded(1, Map.of(0, 995L, 1, 1005L)), eventsOf(HandEnded.class).getFirst());
    }

    private void foldToBigBlind() {
        while (engine.isHandRunning()) {
            String p = toAct();
            run(new Act(p, FOLD, 0));
        }
    }

    @Test
    void deckMustHoldEveryCardOnce() {
        seat(BLINDS_5_10, 1000, 1000);
        List<Card> bad = new ArrayList<>(deck(List.of("2c3d", "4h5s"), "9c9dKhQs2h"));
        bad.set(51, bad.get(0));
        assertThrows(IllegalActionException.class, () -> run(new StartHand(bad)));
        Set<Card> unique = new LinkedHashSet<>(deck(List.of("2c3d", "4h5s"), "9c9dKhQs2h"));
        assertEquals(52, unique.size());
    }
}
