package com.poker.holdem.table.bots;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.poker.holdem.engine.LegalActions;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.engine.TableView.SeatView;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.model.BettingRound;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.PlayerStatus;
import com.poker.holdem.table.BotPolicy.Move;
import com.poker.holdem.table.bots.SmartBotPolicy.Skill;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;

class SmartBotPolicyTest {

    /** Seat 0 (the bot, on the button) against {@code opponents} others, each with a street bet. */
    private static TableView view(BettingRound street, String hole, String board, long pot, long currentBet,
                                  long... opponentBets) {
        List<SeatView> seats = new ArrayList<>();
        seats.add(new SeatView(0, "bot", "Bot", 1_000, false, PlayerStatus.ACTIVE, 0, Card.fromCodes(hole)));
        for (int i = 0; i < opponentBets.length; i++) {
            seats.add(new SeatView(i + 1, "p" + i, "P" + i, 1_000, false, PlayerStatus.ACTIVE, opponentBets[i],
                    List.of()));
        }
        return new TableView(7, 0, street, board.isEmpty() ? List.of() : Card.fromCodes(board), pot, currentBet, 0,
                seats, Optional.empty(), false);
    }

    private static LegalActions facing(long call, long minRaiseTo) {
        return new LegalActions(0, call == 0, call, true, minRaiseTo, 1_000);
    }

    private static int count(SmartBotPolicy bot, TableView view, LegalActions legal, ActionType type) {
        Random random = new Random(3);
        int n = 0;
        for (int i = 0; i < 200; i++) {
            if (bot.decide(view, legal, random).type() == type) {
                n++;
            }
        }
        return n;
    }

    @Test
    void raisesAcesAndFoldsTrashToARaise() {
        for (Skill skill : List.of(Skill.MEDIUM, Skill.HARD)) {
            SmartBotPolicy bot = new SmartBotPolicy(skill, 50);
            // Unraised pot: blinds 5 and 10.
            TableView aces = view(BettingRound.PRE_FLOP, "AsAh", "", 15, 10, 5, 10);
            assertThat(count(bot, aces, facing(10, 20), ActionType.RAISE)).as(skill.name()).isEqualTo(200);
            // Facing a raise to 60 from a full table.
            TableView trash = view(BettingRound.PRE_FLOP, "7c2d", "", 75, 60, 60, 5, 10, 0, 0);
            assertThat(count(bot, trash, facing(60, 110), ActionType.FOLD)).as(skill.name()).isEqualTo(200);
        }
    }

    @Test
    void betsTheNutsAndFoldsAirToABigBet() {
        for (Skill skill : List.of(Skill.MEDIUM, Skill.HARD)) {
            SmartBotPolicy bot = new SmartBotPolicy(skill, 50);
            TableView nuts = view(BettingRound.RIVER, "AsKs", "QsJsTs2d3c", 200, 0, 0);
            assertThat(count(bot, nuts, facing(0, 10), ActionType.RAISE)).as(skill.name()).isEqualTo(200);
            TableView air = view(BettingRound.RIVER, "4h5d", "QsJsTs2d9c", 400, 200, 200);
            assertThat(count(bot, air, facing(200, 400), ActionType.FOLD)).as(skill.name()).isEqualTo(200);
        }
    }

    @Test
    void aggressiveBotsBetMoreThanCautiousOnes() {
        for (Skill skill : List.of(Skill.MEDIUM, Skill.HARD)) {
            // A middling hand after the flop with nobody betting yet.
            TableView view = view(BettingRound.FLOP, "Kh9c", "Ks7d4c", 60, 0, 0, 0);
            int cautious = count(new SmartBotPolicy(skill, 0), view, facing(0, 10), ActionType.RAISE);
            int aggressive = count(new SmartBotPolicy(skill, 100), view, facing(0, 10), ActionType.RAISE);
            assertThat(aggressive).as(skill.name()).isGreaterThanOrEqualTo(cautious);

            TableView bluff = view(BettingRound.TURN, "3h2d", "KsQd8c7h", 60, 0, 0);
            assertThat(count(new SmartBotPolicy(skill, 100), bluff, facing(0, 10), ActionType.RAISE))
                    .as(skill.name()).isGreaterThan(count(new SmartBotPolicy(skill, 0), bluff, facing(0, 10),
                            ActionType.RAISE));
        }
    }

    /** Heads-up after the flop: the bot (seat 0, button) has {@code myBet} in, the other {@code theirBet}. */
    private static TableView headsUp(BettingRound street, String hole, String board, long pot, long myBet,
                                     long theirBet) {
        List<SeatView> seats = List.of(
                new SeatView(0, "bot", "Bot", 1_000, false, PlayerStatus.ACTIVE, myBet, Card.fromCodes(hole)),
                new SeatView(1, "p0", "P0", 1_000, false, PlayerStatus.ACTIVE, theirBet, List.of()));
        return new TableView(7, 0, street, board.isEmpty() ? List.of() : Card.fromCodes(board), pot,
                Math.max(myBet, theirBet), 0, seats, Optional.empty(), false);
    }

    @Test
    void hardCallsSmallBetsWithAHandThatOftenWins() {
        // Bottom pair on the river. A bet of a fifth of the pot is cheap to make with anything, so
        // it says little about the bettor's hand (Hard used to fold this every time).
        TableView small = headsUp(BettingRound.RIVER, "4h3h", "Kd8s4c2c7s", 120, 0, 20);
        TableView big = headsUp(BettingRound.RIVER, "4h3h", "Kd8s4c2c7s", 200, 0, 100);
        int callsSmall = count(new SmartBotPolicy(Skill.HARD, 50), small, facing(20, 40), ActionType.CALL);
        int callsBig = count(new SmartBotPolicy(Skill.HARD, 50), big, facing(100, 200), ActionType.CALL);
        assertThat(callsSmall).isEqualTo(200);
        assertThat(callsBig).isLessThan(callsSmall);
    }

    @Test
    void hardFoldsMoreToARaiseOverItsOwnBetThanToABetAtTheSamePrice() {
        // Second pair on the turn; either way calling costs 100 into a pot of 300.
        TableView bet = headsUp(BettingRound.TURN, "8h7h", "Kd8s4c2h", 300, 0, 100);
        TableView raised = headsUp(BettingRound.TURN, "8h7h", "Kd8s4c2h", 300, 50, 150);
        int foldsToBet = count(new SmartBotPolicy(Skill.HARD, 50), bet, facing(100, 200), ActionType.FOLD);
        int foldsToRaise = count(new SmartBotPolicy(Skill.HARD, 50), raised, new LegalActions(0, false, 100, true,
                250, 1_000), ActionType.FOLD);
        assertThat(foldsToRaise).isGreaterThan(foldsToBet);
    }

    @Test
    void raisesStayWithinTheLegalRange() {
        SmartBotPolicy bot = new SmartBotPolicy(Skill.HARD, 100);
        TableView view = view(BettingRound.FLOP, "AsAh", "AdAc2s", 5_000, 0, 0);
        Move move = bot.decide(view, new LegalActions(0, true, 0, true, 10, 300), new Random(1));
        assertThat(move.type()).isIn(ActionType.RAISE, ActionType.CHECK);
        if (move.type() == ActionType.RAISE) {
            assertThat(move.amount()).isBetween(10L, 300L);
        }
    }

    @Test
    void decidesQuicklyAtAFullTable() {
        SmartBotPolicy bot = new SmartBotPolicy(Skill.HARD, 50);
        TableView view = view(BettingRound.PRE_FLOP, "QsJs", "", 15, 10, 5, 10, 0, 0, 0, 0, 0, 0);
        Random random = new Random(1);
        bot.decide(view, facing(10, 20), random); // warm up
        long start = System.nanoTime();
        for (int i = 0; i < 20; i++) {
            bot.decide(view, facing(10, 20), random);
        }
        long perDecisionMs = (System.nanoTime() - start) / 20 / 1_000_000;
        assertThat(perDecisionMs).isLessThan(100);
    }

    @Test
    void styleMustBeZeroToHundred() {
        assertThatThrownBy(() -> new SmartBotPolicy(Skill.HARD, 101)).isInstanceOf(IllegalArgumentException.class);
    }
}
