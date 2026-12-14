package com.poker.holdem.table.bots;

import static org.assertj.core.api.Assertions.assertThat;

import com.poker.holdem.engine.LegalActions;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.engine.TableView.SeatView;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.model.BettingRound;
import com.poker.holdem.model.Card;
import com.poker.holdem.model.PlayerStatus;
import com.poker.holdem.table.bots.Coach.Draw;
import com.poker.holdem.table.bots.Coach.Made;
import com.poker.holdem.table.bots.Coach.Move;
import com.poker.holdem.table.bots.Coach.Verdict;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CoachTest {

    /** Seat 0 (the person, on the button) against others, each with a street bet. */
    private static TableView view(BettingRound street, String hole, String board, long pot, long currentBet,
                                  long... opponentBets) {
        List<SeatView> seats = new ArrayList<>();
        seats.add(new SeatView(0, "me", "Me", 1_000, false, PlayerStatus.ACTIVE, 0, Card.fromCodes(hole)));
        for (int i = 0; i < opponentBets.length; i++) {
            seats.add(new SeatView(i + 1, "b" + i, "B" + i, 1_000, false, PlayerStatus.ACTIVE, opponentBets[i],
                    List.of()));
        }
        return new TableView(7, 0, street, board.isEmpty() ? List.of() : Card.fromCodes(board), pot, currentBet, 0,
                seats, Optional.empty(), false);
    }

    private static LegalActions facing(long call, long minRaiseTo) {
        return new LegalActions(0, call == 0, call, true, minRaiseTo, 1_000);
    }

    @Test
    void raisesAcesAndFoldsTrashToARaise() {
        Coach.Hint aces = new Coach(10).advise(view(BettingRound.PRE_FLOP, "AsAh", "", 15, 10, 5, 10),
                facing(10, 20));
        assertThat(aces.move()).isEqualTo(Move.RAISE);
        assertThat(aces.reason()).isEqualTo(Coach.Reason.OPEN_RAISE);
        assertThat(aces.made()).isEqualTo(Made.PREFLOP);
        assertThat(aces.startingTopPercent()).isLessThanOrEqualTo(1);

        Coach.Hint trash = new Coach(10).advise(view(BettingRound.PRE_FLOP, "7c2d", "", 75, 60, 60, 5, 10, 0, 0),
                facing(60, 110));
        assertThat(trash.move()).isEqualTo(Move.FOLD);
        assertThat(trash.reason()).isEqualTo(Coach.Reason.PRICE_TOO_HIGH);
    }

    @Test
    void showsWhatACallNeedsAndRaisesTopPairWithTheBestKicker() {
        // The mockup's spot: a bot bets 40 into 80 on J-8-3; calling 40 to win 160 needs 25%.
        Coach.Hint hint = new Coach(10).advise(view(BettingRound.FLOP, "AhJc", "Jd8c3s", 120, 40, 40),
                facing(40, 80));
        assertThat(hint.neededPercent()).isEqualTo(25);
        assertThat(hint.callAmount()).isEqualTo(40);
        assertThat(hint.made()).isEqualTo(Made.TOP_PAIR);
        assertThat(hint.winPercent()).isBetween(60, 90);
        assertThat(hint.move()).isEqualTo(Move.RAISE);
        assertThat(hint.amount()).isBetween(80L, 1_000L);
        assertThat(hint.reads()).singleElement().satisfies(r -> {
            assertThat(r.seat()).isEqualTo(1);
            assertThat(r.topPercent()).isLessThan(100);
        });
    }

    @Test
    void betsTheNutsAndFoldsAirToABigBet() {
        Coach.Hint nuts = new Coach(10).advise(view(BettingRound.RIVER, "AsKs", "QsJsTs2d3c", 200, 0, 0),
                facing(0, 10));
        assertThat(nuts.move()).isEqualTo(Move.BET);
        assertThat(nuts.made()).isEqualTo(Made.STRAIGHT_FLUSH);
        assertThat(nuts.winPercent()).isEqualTo(100);

        Coach.Hint air = new Coach(10).advise(view(BettingRound.RIVER, "4h5d", "QsJsTs2d9c", 400, 200, 200),
                facing(200, 400));
        assertThat(air.move()).isEqualTo(Move.FOLD);
        assertThat(air.made()).isEqualTo(Made.NOTHING);
    }

    @Test
    void checksAWeakHandWhenNobodyBet() {
        Coach.Hint hint = new Coach(10).advise(view(BettingRound.TURN, "4h5d", "KsJc8d2c", 100, 0, 0, 0),
                facing(0, 10));
        assertThat(hint.move()).isEqualTo(Move.CHECK);
        assertThat(hint.needed()).isZero();
        assertThat(hint.draw()).isEqualTo(Draw.NONE);
    }

    @Test
    void sameSpotSameAdvice() {
        TableView spot = view(BettingRound.FLOP, "9h8h", "Th7c2h", 90, 30, 30, 0);
        Coach.Hint a = new Coach(10).advise(spot, facing(30, 60));
        Coach.Hint b = new Coach(10).advise(spot, facing(30, 60));
        assertThat(a).isEqualTo(b);
        assertThat(a.draw()).isEqualTo(Draw.FLUSH_AND_STRAIGHT_DRAW);
    }

    @Test
    void namesMadeHandsAndDraws() {
        assertThat(Coach.made(Card.fromCodes("QhQd"), Card.fromCodes("Jc8s3d"))).isEqualTo(Made.OVERPAIR);
        assertThat(Coach.made(Card.fromCodes("Kh8d"), Card.fromCodes("Jc8s3d"))).isEqualTo(Made.SECOND_PAIR);
        assertThat(Coach.made(Card.fromCodes("Kh3h"), Card.fromCodes("Jc8s3d"))).isEqualTo(Made.WEAK_PAIR);
        assertThat(Coach.made(Card.fromCodes("4h4d"), Card.fromCodes("Jc8s3d"))).isEqualTo(Made.WEAK_PAIR);
        assertThat(Coach.made(Card.fromCodes("Jh8d"), Card.fromCodes("Jc8s3d"))).isEqualTo(Made.TWO_PAIR);
        assertThat(Coach.made(Card.fromCodes("AhKd"), Card.fromCodes("JcJs3d"))).isEqualTo(Made.NOTHING);
        assertThat(Coach.made(Card.fromCodes("8h8d"), Card.fromCodes("Jc8s3d"))).isEqualTo(Made.TRIPS);
        assertThat(Coach.made(Card.fromCodes("2h3d"), Card.fromCodes("AsKsQsJsTs"))).isEqualTo(Made.PLAYING_THE_BOARD);
        assertThat(Coach.made(Card.fromCodes("9h8d"), Card.fromCodes("Jc7sTd"))).isEqualTo(Made.STRAIGHT);

        assertThat(Coach.draw(Card.fromCodes("9h8d"), Card.fromCodes("Tc7s2d"))).isEqualTo(Draw.OPEN_ENDED);
        assertThat(Coach.draw(Card.fromCodes("9h8d"), Card.fromCodes("Jc7s2d"))).isEqualTo(Draw.GUTSHOT);
        assertThat(Coach.draw(Card.fromCodes("AhKh"), Card.fromCodes("7h2h9c"))).isEqualTo(Draw.FLUSH_DRAW);
        assertThat(Coach.draw(Card.fromCodes("AhKh"), Card.fromCodes("7h2h9c5s4d"))).isEqualTo(Draw.NONE);
        // The straight needs only board cards: not the player's draw.
        assertThat(Coach.draw(Card.fromCodes("2c2d"), Card.fromCodes("9h8sTd"))).isEqualTo(Draw.NONE);
    }

    @Test
    void gradesFollowingTheAdviceAsGood() {
        Coach coach = new Coach(10);
        Coach.Hint hint = coach.advise(view(BettingRound.FLOP, "AhJc", "Jd8c3s", 120, 40, 40), facing(40, 80));
        Coach.Note note = coach.grade(hint, ActionType.RAISE, hint.amount(), hint.amount());
        assertThat(note.verdict()).isEqualTo(Verdict.GOOD);
        assertThat(note.played()).isEqualTo(Move.RAISE);
        assertThat(note.cost()).isZero();
        // Calling instead leaves chips on the table: could be better, never costly.
        Coach.Note called = coach.grade(hint, ActionType.CALL, 40, 40);
        assertThat(called.verdict()).isEqualTo(Verdict.COULD_BE_BETTER);
        assertThat(called.amount()).isEqualTo(40);
    }

    @Test
    void foldingAStrongHandToASmallBetIsCostly() {
        Coach coach = new Coach(10);
        Coach.Hint hint = coach.advise(view(BettingRound.FLOP, "AhJc", "Jd8c3s", 120, 40, 40), facing(40, 80));
        Coach.Note note = coach.grade(hint, ActionType.FOLD, 0, 0);
        assertThat(note.verdict()).isEqualTo(Verdict.COSTLY);
        assertThat(note.cost()).isGreaterThan(40);
    }

    @Test
    void callingABigBetWithAirIsCostly() {
        Coach coach = new Coach(10);
        Coach.Hint hint = coach.advise(view(BettingRound.RIVER, "4h5d", "QsJsTs2d9c", 400, 200, 200),
                facing(200, 400));
        Coach.Note note = coach.grade(hint, ActionType.CALL, 200, 200);
        assertThat(note.verdict()).isEqualTo(Verdict.COSTLY);
        assertThat(note.cost()).isGreaterThan(100);
    }

    @Test
    void foldingWhenCheckingIsFreeIsNeverGood() {
        Coach coach = new Coach(10);
        Coach.Hint hint = coach.advise(view(BettingRound.TURN, "4h5d", "KsJc8d2c", 100, 0, 0, 0), facing(0, 10));
        Coach.Note note = coach.grade(hint, ActionType.FOLD, 0, 0);
        assertThat(note.verdict()).isNotEqualTo(Verdict.GOOD);
    }

    @Test
    void aCloseCallIsGoodEitherWay() {
        Coach coach = new Coach(10);
        Coach.Hint close = new Coach.Hint(3, BettingRound.TURN, 0.31, 0.33, Move.FOLD, 0, Coach.Reason.PRICE_TOO_HIGH,
                Made.NOTHING, Draw.FLUSH_DRAW, 30, 1, 200, 100, List.of());
        assertThat(coach.grade(close, ActionType.CALL, 100, 100).verdict()).isEqualTo(Verdict.GOOD);
        assertThat(coach.grade(close, ActionType.FOLD, 0, 0).verdict()).isEqualTo(Verdict.GOOD);
    }
}
