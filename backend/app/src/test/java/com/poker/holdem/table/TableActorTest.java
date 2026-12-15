package com.poker.holdem.table;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.poker.holdem.engine.Command;
import com.poker.holdem.engine.Command.Act;
import com.poker.holdem.engine.Command.SitDown;
import com.poker.holdem.engine.TableConfig;
import com.poker.holdem.engine.TableEngine;
import com.poker.holdem.engine.TableEvent;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.persistence.entity.HandActionType;
import com.poker.holdem.persistence.entity.HandOutcome;
import com.poker.holdem.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TableActorTest {

    private static final TableConfig CONFIG = new TableConfig(5, 10, 0, 6);
    private static final TableRuntimeProperties PROPS = new TableRuntimeProperties(
            Duration.ofSeconds(30), Duration.ofSeconds(45), Duration.ofSeconds(4), Duration.ofSeconds(1), 2, null);

    private MutableClock clock;
    private ManualTimers timers;
    private RecordingPersistence saved;
    private TableActor actor;
    private final List<TableEvent> events = new ArrayList<>();

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        timers = new ManualTimers(clock);
        saved = new RecordingPersistence();
        actor = newActor(saved);
        actor.subscribe(update -> events.addAll(update.events()));
    }

    private TableActor newActor(TablePersistence persistence) {
        // Runnable::run as the mailbox: every task runs at once on the test thread.
        return new TableActor(1L, new TableEngine(CONFIG), persistence, timers, Runnable::run, clock, PROPS,
                new Random(7), new SimpleBotPolicy(), new Random(11));
    }

    private void sit(int... seats) {
        for (int s : seats) {
            actor.submit(new SitDown("p" + s, "Player " + s, s, 1000)).join();
        }
    }

    private void act(String player, ActionType type) {
        actor.submit(new Act(player, type, 0)).join();
    }

    private TableView view() {
        return actor.view(null).join();
    }

    private String toAct() {
        TableView v = view();
        return v.toActSeat() < 0 ? "nobody" : "p" + v.toActSeat();
    }

    @Test
    void winnerWithoutShowdownMayShowUntilTheNextHandAndItIsSaved() {
        sit(0, 1);
        timers.advance(PROPS.nextHandDelay());
        String folder = toAct();
        String winner = folder.equals("p0") ? "p1" : "p0";
        act(folder, ActionType.FOLD);

        HandRecord hand = saved.hands.getFirst();
        assertFalse(hand.players().stream().anyMatch(HandRecord.PlayerRecord::cardsShown));
        assertTrue(actor.view(winner).join().canShowCards());
        assertFalse(actor.view(folder).join().canShowCards(), "folded cards can't be shown");

        actor.submit(new Command.ShowCards(winner)).join();
        assertTrue(events.getLast() instanceof TableEvent.CardsShown);
        int winnerSeat = Integer.parseInt(winner.substring(1));
        assertEquals(List.of("hand 1 seat " + winnerSeat), saved.shownAfterHand);
        assertFalse(actor.view(winner).join().canShowCards(), "only once");

        timers.advance(PROPS.nextHandDelay());
        assertEquals(2, view().handNumber(), "the next hand still starts on time");
    }

    @Test
    void drainingLetsTheRunningHandFinishButStartsNoNewOne() {
        sit(0, 1);
        timers.advance(PROPS.nextHandDelay());
        assertEquals(1, view().handNumber());

        var drained = actor.drain();
        assertFalse(drained.isDone(), "a hand is running");
        act(toAct(), ActionType.FOLD);
        assertTrue(drained.isDone(), "done once the hand ended");
        assertEquals(1, saved.hands.size(), "the hand was recorded before handing off");

        timers.advance(Duration.ofMinutes(5));
        assertEquals(1, view().handNumber(), "no new hand while draining");
    }

    @Test
    void drainingATableBetweenHandsIsDoneAtOnce() {
        sit(0, 1);
        assertTrue(actor.drain().isDone());
        timers.advance(Duration.ofMinutes(1));
        assertEquals(0, view().handNumber(), "the pending hand start was cancelled");
    }

    @Test
    void closingADrainingTableFailsTheDrain() {
        sit(0, 1);
        timers.advance(PROPS.nextHandDelay());
        var drained = actor.drain();
        actor.close().join();
        assertTrue(drained.isCompletedExceptionally());
    }

    @Test
    void handStartsByItselfAfterThePauseOnceTwoPlayersSit() {
        sit(0);
        timers.advance(Duration.ofMinutes(1));
        assertEquals(0, view().handNumber(), "one player can't start a hand");

        sit(1);
        timers.advance(Duration.ofSeconds(3));
        assertEquals(0, view().handNumber());
        timers.advance(Duration.ofSeconds(1));
        assertEquals(1, view().handNumber());
        assertTrue(saved.commands.getFirst().startsHand(), "the hand's start is saved first");
    }

    @Test
    void actionClockAndTimeBankThenAutoFold() {
        sit(0, 1);
        timers.advance(PROPS.nextHandDelay());
        assertEquals("p0", toAct());

        timers.advance(Duration.ofSeconds(74));
        assertEquals("p0", toAct(), "30 s clock plus the 45 s time bank");
        timers.advance(Duration.ofSeconds(1));
        TableEvent.ActionTaken folded = events.stream().filter(TableEvent.ActionTaken.class::isInstance)
                .map(TableEvent.ActionTaken.class::cast).reduce((a, b) -> b).orElseThrow();
        assertEquals(ActionType.FOLD, folded.type());
        assertEquals(1, saved.hands.size(), "the folded hand was saved");

        // The bank is spent: in the next hand p0 only gets the 30 s action clock.
        timers.advance(PROPS.nextHandDelay());
        act("p1", ActionType.CALL); // p1 has the button now
        assertEquals("p0", toAct());
        timers.advance(Duration.ofSeconds(30));
        assertEquals(ActionType.CHECK, lastAction().type(), "big blind times out into a check");
    }

    @Test
    void twoMissedTurnsInARowSitThePlayerOut() {
        sit(0, 1, 2);
        timers.advance(PROPS.nextHandDelay());
        String away = toAct();
        timers.advance(Duration.ofSeconds(75)); // clock + bank: folded, one missed turn
        assertFalse(seat(away).sittingOut(), "one missed turn is not enough");
        while (view().toActSeat() >= 0) {
            act(toAct(), ActionType.FOLD);
        }

        // Next hand: missing the turn again sits them out, and they're still folded.
        timers.advance(PROPS.nextHandDelay());
        while (!toAct().equals(away)) {
            callOrCheck(toAct());
        }
        timers.advance(Duration.ofSeconds(30)); // the bank is spent
        assertTrue(seat(away).sittingOut());
        assertTrue(events.stream().anyMatch(e -> e instanceof TableEvent.PlayerSatOut));
        while (view().toActSeat() >= 0) {
            act(toAct(), ActionType.FOLD);
        }
        assertTrue(saved.hands.getLast().seatsAfter().stream()
                .filter(s -> s.playerId().equals(away)).findFirst().orElseThrow().sittingOut(),
                "saved with the hand, so the seat shows as sitting out");

        timers.advance(PROPS.nextHandDelay());
        assertEquals(3, view().handNumber());
        assertTrue(actor.view(away).join().seats().stream().filter(s -> s.playerId().equals(away))
                .findFirst().orElseThrow().holeCards().isEmpty(), "not dealt in");
    }

    @Test
    void actingInBetweenStartsTheCountAgain() {
        sit(0, 1, 2);
        timers.advance(PROPS.nextHandDelay());
        String player = toAct();
        timers.advance(Duration.ofSeconds(75));
        while (view().toActSeat() >= 0) {
            act(toAct(), ActionType.FOLD);
        }

        timers.advance(PROPS.nextHandDelay());
        while (!toAct().equals(player)) {
            callOrCheck(toAct());
        }
        callOrCheck(player); // back in time
        while (!toAct().equals(player)) {
            callOrCheck(toAct());
        }
        timers.advance(Duration.ofSeconds(30));
        assertFalse(seat(player).sittingOut(), "one missed turn since they last acted");
    }

    private void callOrCheck(String player) {
        try {
            act(player, ActionType.CALL);
        } catch (java.util.concurrent.CompletionException e) {
            act(player, ActionType.CHECK);
        }
    }

    private TableView.SeatView seat(String playerId) {
        return view().seats().stream().filter(s -> playerId.equals(s.playerId())).findFirst().orElseThrow();
    }

    @Test
    void onlyTimeBeyondTheActionClockComesOutOfTheBank() {
        sit(0, 1);
        timers.advance(PROPS.nextHandDelay());
        timers.advance(Duration.ofSeconds(40));
        act("p0", ActionType.CALL); // 10 s over the clock: 35 s of bank left
        act("p1", ActionType.CHECK);
        act("p1", ActionType.CHECK); // flop: big blind first

        assertEquals("p0", toAct());
        timers.advance(Duration.ofSeconds(64));
        assertEquals("p0", toAct());
        timers.advance(Duration.ofSeconds(1));
        assertEquals("p1", toAct(), "p0 timed out after 30 + 35 s and checked");
    }

    @Test
    void updatesCarryTheClockOfThePersonToAct() {
        List<TurnClock> clocks = new ArrayList<>();
        actor.subscribe(update -> clocks.add(update.clock()));
        sit(0, 1);
        assertFalse(clocks.getLast().running(), "no clock between hands");

        timers.advance(PROPS.nextHandDelay());
        TurnClock p0 = clocks.getLast();
        assertEquals(0, p0.seat());
        assertEquals(Duration.ofSeconds(30), p0.actionLeft(clock.instant()));
        assertEquals(Duration.ofSeconds(45), p0.timeBankLeft(clock.instant()));

        timers.advance(Duration.ofSeconds(40));
        assertEquals(Duration.ZERO, p0.actionLeft(clock.instant()));
        assertEquals(Duration.ofSeconds(35), p0.timeBankLeft(clock.instant()));
        assertEquals(p0, actor.turnClock().join(), "asking gives the same clock");

        act("p0", ActionType.CALL);
        TurnClock p1 = clocks.getLast();
        assertEquals(1, p1.seat());
        assertEquals(Duration.ofSeconds(30), p1.actionLeft(clock.instant()));
        act("p1", ActionType.CHECK);
        act("p1", ActionType.CHECK);
        assertEquals(Duration.ofSeconds(35), clocks.getLast().timeBank(), "p0's bank after spending 10 s");

        act("p0", ActionType.FOLD);
        assertFalse(clocks.getLast().running(), "the hand is over");
    }

    @Test
    void anOldTimerDoesNothingAfterThePlayerActed() {
        sit(0, 1);
        timers.advance(PROPS.nextHandDelay());
        timers.advance(Duration.ofSeconds(29));
        act("p0", ActionType.CALL);
        timers.advance(Duration.ofSeconds(46)); // past p0's first deadline
        assertEquals("p1", toAct(), "p1 has a fresh clock");
    }

    @Test
    void finishedHandIsRecordedWithOutcomesThatNetToZero() {
        sit(0, 1);
        timers.advance(PROPS.nextHandDelay());
        actor.submit(new Act("p0", ActionType.RAISE, 30)).join();
        act("p1", ActionType.FOLD);

        HandRecord hand = saved.hands.getFirst();
        assertEquals(1, hand.handNumber());
        assertEquals(0, hand.buttonSeat());
        HandRecord.PlayerRecord p0 = hand.players().stream().filter(p -> p.seat() == 0).findFirst().orElseThrow();
        HandRecord.PlayerRecord p1 = hand.players().stream().filter(p -> p.seat() == 1).findFirst().orElseThrow();
        assertEquals(HandOutcome.WON_UNCONTESTED, p0.outcome());
        assertEquals(HandOutcome.FOLDED, p1.outcome());
        assertEquals(10, p0.netResult());
        assertEquals(-10, p1.netResult());
        assertEquals(List.of(HandActionType.SMALL_BLIND, HandActionType.BIG_BLIND, HandActionType.RAISE,
                        HandActionType.FOLD, HandActionType.RETURNED),
                hand.actions().stream().map(HandRecord.ActionRecord::type).toList());
        HandRecord.ActionRecord raise = hand.actions().get(2);
        assertEquals(25, raise.amount(), "chips added on top of the small blind");
        assertEquals(30L, raise.streetTotal(), "raised to 30");
        HandRecord.ActionRecord returned = hand.actions().get(4);
        assertEquals(0, returned.seat());
        assertEquals(20, returned.amount(), "the 20 nobody called goes back");
        assertNull(returned.streetTotal());
        assertEquals(2, p0.holeCards().size());
        assertTrue(saved.commands.size() >= 2, "start and the raise were logged; the last action ends the hand");
    }

    @Test
    void botsPlayWholeHandsOnTheirOwn() {
        for (int i = 0; i < 4; i++) {
            actor.addBot("bot" + i, "Bot " + i, i, 1000).join();
        }
        for (int step = 0; step < 2000 && saved.hands.size() < 25; step++) {
            timers.advance(Duration.ofSeconds(1));
        }
        assertTrue(saved.hands.size() >= 25, "bots finished " + saved.hands.size() + " hands");
        for (HandRecord hand : saved.hands) {
            assertEquals(0, hand.players().stream().mapToLong(HandRecord.PlayerRecord::netResult).sum(),
                    "chips only move between players");
        }
    }

    @Test
    void eachBotDecidesWithItsOwnPolicy() {
        List<String> asked = new ArrayList<>();
        BotPolicy folder = (v, legal, r) -> {
            asked.add("folder");
            return new BotPolicy.Move(legal.canCheck() ? ActionType.CHECK : ActionType.FOLD, 0);
        };
        BotPolicy caller = (v, legal, r) -> {
            asked.add("caller");
            return new BotPolicy.Move(legal.canCheck() ? ActionType.CHECK : ActionType.CALL, 0);
        };
        actor.addBot("a", "A", 0, 1000, folder).join();
        actor.addBot("b", "B", 1, 1000, caller).join();
        for (int step = 0; step < 120 && !(asked.contains("folder") && asked.contains("caller")); step++) {
            timers.advance(Duration.ofSeconds(1));
        }
        assertTrue(asked.contains("folder") && asked.contains("caller"), "both policies were asked: " + asked);
    }

    @Test
    void handEndedHookRunsAfterEachHandAndMayReseatABot() {
        List<Integer> hookHands = new ArrayList<>();
        actor.onHandEnded(ctx -> {
            hookHands.add(ctx.engine().handNumber());
            if (ctx.engine().handNumber() == 1) {
                actor.removeBot(ctx, "b");
                actor.seatBot(ctx, "c", "C", 1, 500, new SimpleBotPolicy());
            }
        });
        actor.addBot("a", "A", 0, 1000).join();
        actor.addBot("b", "B", 1, 1000).join();
        for (int step = 0; step < 200 && saved.hands.size() < 2; step++) {
            timers.advance(Duration.ofSeconds(1));
        }
        assertTrue(hookHands.size() >= 2, "the hook ran after each hand: " + hookHands);
        assertTrue(view().seats().stream().anyMatch(seat -> seat.playerId().equals("c")), "C took B's seat");
        assertFalse(view().seats().stream().anyMatch(seat -> seat.playerId().equals("b")));
    }

    @Test
    void aZeroActionTimeoutMeansNoClock() {
        TableRuntimeProperties relaxed = PROPS.withClock(0L, 0L);
        TableActor noClock = new TableActor(2L, new TableEngine(CONFIG), saved, timers, Runnable::run, clock,
                relaxed, new Random(7), new SimpleBotPolicy(), new Random(11));
        noClock.submit(new SitDown("p0", "Player 0", 0, 1000)).join();
        noClock.submit(new SitDown("p1", "Player 1", 1, 1000)).join();
        timers.advance(PROPS.nextHandDelay());
        int toAct = noClock.view(null).join().toActSeat();
        assertTrue(toAct >= 0);
        assertFalse(noClock.turnClock().join().running(), "no clock to show");
        timers.advance(Duration.ofHours(5));
        assertEquals(toAct, noClock.view(null).join().toActSeat(), "still their turn hours later");
    }

    @Test
    void aCallAfterTheTablesThreadStoppedFailsLikeAClosedTable() {
        // A handoff closes the table and stops its thread; a request that found the table just
        // before must get "closed" (and fall back), not an exception from the stopped thread.
        java.util.concurrent.ExecutorService thread = java.util.concurrent.Executors.newSingleThreadExecutor();
        TableActor stopped = new TableActor(3L, new TableEngine(CONFIG), saved, timers, thread, clock, PROPS,
                new Random(7), new SimpleBotPolicy(), new Random(11));
        stopped.close().join();
        thread.shutdown();

        java.util.concurrent.CompletionException failed =
                assertThrows(java.util.concurrent.CompletionException.class, () -> stopped.view(null).join());
        assertTrue(failed.getCause() instanceof java.util.NoSuchElementException, failed.getCause().toString());
        failed = assertThrows(java.util.concurrent.CompletionException.class, () -> stopped.turnClock().join());
        assertTrue(failed.getCause() instanceof java.util.NoSuchElementException, failed.getCause().toString());
    }

    @Test
    void aggressiveBotsBetAndRaiseMoreThanCautiousOnes() {
        double cautious = betsAndRaisesPerHand(0);
        double balanced = betsAndRaisesPerHand(SimpleBotPolicy.BALANCED);
        double aggressive = betsAndRaisesPerHand(100);
        assertTrue(cautious < balanced && balanced < aggressive,
                "bets and raises per hand: cautious " + cautious + ", balanced " + balanced + ", aggressive " + aggressive);
    }

    /** Four bots of one style play 150 hands; how many bets and raises a hand on average. */
    private double betsAndRaisesPerHand(int style) {
        events.clear();
        setUp();
        for (int i = 0; i < 4; i++) {
            actor.addBot("bot" + i, "Bot " + i, i, 100_000, new SimpleBotPolicy(style)).join();
        }
        for (int step = 0; step < 20_000 && saved.hands.size() < 150; step++) {
            timers.advance(Duration.ofSeconds(1));
        }
        long aggressive = events.stream().filter(TableEvent.ActionTaken.class::isInstance)
                .map(TableEvent.ActionTaken.class::cast)
                .filter(a -> a.type() == ActionType.BET || a.type() == ActionType.RAISE).count();
        return (double) aggressive / saved.hands.size();
    }

    @Test
    void botStyleMustBeFrom0To100() {
        assertThrows(IllegalArgumentException.class, () -> new SimpleBotPolicy(101));
        assertThrows(IllegalArgumentException.class, () -> new SimpleBotPolicy(-1));
    }

    @Test
    void runningHandIsRebuiltFromTheLogAfterARestart() {
        sit(0, 1, 2);
        timers.advance(PROPS.nextHandDelay());
        act(toAct(), ActionType.CALL);
        actor.submit(new Act(toAct(), ActionType.RAISE, 40)).join();
        act(toAct(), ActionType.CALL);

        // Through JSON, as the database stores it.
        List<LoggedCommand> log = saved.commands.stream().map(c -> LoggedCommand.fromJson(c.toJson())).toList();
        TableActor rebuilt = newActor(TablePersistence.none());
        TableEngine.Snapshot ignored = new TableEngine.Snapshot(-1, 0, List.of());
        rebuilt.recover(CONFIG, ignored, log).join();

        for (String viewer : List.of("p0", "p1", "p2")) {
            assertEquals(actor.view(viewer).join(), rebuilt.view(viewer).join(), "view of " + viewer);
        }
        String next = toAct();
        List<TableEvent> original = actor.submit(new Act(next, ActionType.FOLD, 0)).join();
        List<TableEvent> replayed = rebuilt.submit(new Act(next, ActionType.FOLD, 0)).join();
        assertEquals(original, replayed, "both tables carry on the same way");
    }

    @Test
    void tableBetweenHandsIsRebuiltFromTheSnapshot() {
        sit(0, 1);
        TableEngine.Snapshot snapshot = actor.call(ctx -> ctx.engine().snapshot()).join();
        TableActor rebuilt = newActor(TablePersistence.none());
        rebuilt.recover(CONFIG, snapshot, List.of()).join();
        assertEquals(view(), rebuilt.view(null).join());
        assertFalse(rebuilt.view(null).join().seats().isEmpty());
    }

    private TableEvent.ActionTaken lastAction() {
        return events.stream().filter(TableEvent.ActionTaken.class::isInstance)
                .map(TableEvent.ActionTaken.class::cast).reduce((a, b) -> b).orElseThrow();
    }

    /** Timers that fire only when the test moves time forward. */
    static final class ManualTimers implements TableTimers {
        private record Task(Instant due, long order, Runnable work, boolean[] cancelled) {}

        private final MutableClock clock;
        private final List<Task> tasks = new ArrayList<>();
        private long order;

        ManualTimers(MutableClock clock) {
            this.clock = clock;
        }

        @Override
        public Scheduled schedule(Duration delay, Runnable task) {
            boolean[] cancelled = {false};
            tasks.add(new Task(clock.instant().plus(delay), order++, task, cancelled));
            return () -> cancelled[0] = true;
        }

        /** Moves time forward, running every task that comes due, in order. */
        void advance(Duration duration) {
            Instant end = clock.instant().plus(duration);
            while (true) {
                Task next = tasks.stream().filter(t -> !t.cancelled()[0] && !t.due().isAfter(end))
                        .min(Comparator.comparing(Task::due).thenComparing(Task::order)).orElse(null);
                if (next == null) {
                    break;
                }
                tasks.remove(next);
                if (next.due().isAfter(clock.instant())) {
                    clock.advance(Duration.between(clock.instant(), next.due()));
                }
                next.work().run();
            }
            clock.advance(Duration.between(clock.instant(), end));
        }
    }

    static final class RecordingPersistence implements TablePersistence {
        final List<LoggedCommand> commands = new ArrayList<>();
        final List<HandRecord> hands = new ArrayList<>();
        final List<String> shownAfterHand = new ArrayList<>();

        @Override
        public void commandApplied(long tableId, int handNumber, int sequence, LoggedCommand command) {
            if (sequence == 0) {
                commands.clear();
            }
            commands.add(command);
        }

        @Override
        public void handFinished(HandRecord record) {
            hands.add(record);
        }

        @Override
        public void cardsShown(long tableId, int handNumber, int seat) {
            shownAfterHand.add("hand " + handNumber + " seat " + seat);
        }
    }
}
