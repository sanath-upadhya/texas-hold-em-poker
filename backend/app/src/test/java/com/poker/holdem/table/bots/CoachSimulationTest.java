package com.poker.holdem.table.bots;

import static org.assertj.core.api.Assertions.assertThat;

import com.poker.holdem.engine.LegalActions;
import com.poker.holdem.engine.TableView;
import com.poker.holdem.model.ActionType;
import com.poker.holdem.table.BotPolicy;
import com.poker.holdem.table.practice.BotDifficulty;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * The coach over many hands on the real engine: its hints must be quick (they're worked out on
 * the table's thread), someone who always follows them must hold their own against the Hard bots
 * and beat the weaker ones, and its verdicts must call more of a weak player's moves costly than
 * of a strong one's.
 */
class CoachSimulationTest {

    /** Plays exactly as the coach suggests, timing each hint. */
    private static final class Follower implements BotPolicy {
        final Coach coach = new Coach(BotMatch.BIG_BLIND);
        final List<Long> nanos = new ArrayList<>();

        @Override
        public Move decide(TableView view, LegalActions legal, Random random) {
            long start = System.nanoTime();
            Coach.Hint hint = coach.advise(view, legal);
            nanos.add(System.nanoTime() - start);
            return switch (hint.move()) {
                case FOLD -> new Move(ActionType.FOLD, 0);
                case CHECK -> new Move(ActionType.CHECK, 0);
                case CALL -> new Move(ActionType.CALL, 0);
                case BET, RAISE, ALL_IN -> new Move(ActionType.RAISE, hint.amount());
            };
        }
    }

    /** Plays like {@code bot} while a coach grades each of its moves. */
    private static final class Graded implements BotPolicy {
        final BotPolicy bot;
        final Coach coach = new Coach(BotMatch.BIG_BLIND);
        final Map<Coach.Verdict, Integer> verdicts = new EnumMap<>(Coach.Verdict.class);

        Graded(BotPolicy bot) {
            this.bot = bot;
        }

        @Override
        public Move decide(TableView view, LegalActions legal, Random random) {
            Coach.Hint hint = coach.advise(view, legal);
            Move move = bot.decide(view, legal, random);
            long before = view.seats().stream().filter(s -> s.seat() == legal.seat()).findFirst().orElseThrow()
                    .streetBet();
            long added = switch (move.type()) {
                case CALL -> legal.callAmount();
                case BET, RAISE, ALL_IN -> Math.min(move.amount(), legal.maxRaiseTo()) - before;
                default -> 0;
            };
            ActionType type = move.type() == ActionType.RAISE && view.currentBet() == 0 ? ActionType.BET : move.type();
            Coach.Note note = coach.grade(hint, type, added, before + added);
            verdicts.merge(note.verdict(), 1, Integer::sum);
            return move;
        }

        double costlyShare() {
            int all = verdicts.values().stream().mapToInt(Integer::intValue).sum();
            return verdicts.getOrDefault(Coach.Verdict.COSTLY, 0) / (double) Math.max(1, all);
        }
    }

    @Test
    void hintsAreQuick() {
        Follower follower = new Follower();
        List<BotPolicy> table = new ArrayList<>(List.of(follower));
        for (int i = 0; i < 5; i++) {
            table.add(BotDifficulty.HARD.policy(20 + i * 15));
        }
        BotMatch.play(table, 300, 17);
        long[] ms = follower.nanos.stream().skip(200).mapToLong(n -> n / 1_000).sorted().toArray(); // microseconds
        long p50 = ms[ms.length / 2];
        long p99 = ms[(int) (ms.length * 0.99)];
        long max = ms[ms.length - 1];
        System.out.printf("Coach hint time over %d hints, six-handed: median %.1f ms, p99 %.1f ms, max %.1f ms%n",
                ms.length, p50 / 1000.0, p99 / 1000.0, max / 1000.0);
        assertThat(p99).as("p99 microseconds").isLessThan(60_000);
    }

    @Test
    void followingTheCoachHoldsItsOwnAgainstHardAndBeatsTheWeakerBots() {
        for (int style : new int[] {20, 50, 80}) {
            BotMatch.Result hard = BotMatch.play(List.of(new Follower(), BotDifficulty.HARD.policy(style)), 1000,
                    101 + style);
            BotMatch.Result medium = BotMatch.play(List.of(new Follower(), BotDifficulty.MEDIUM.policy(style)), 800,
                    202 + style);
            BotMatch.Result easy = BotMatch.play(List.of(new Follower(), BotDifficulty.EASY.policy(style)), 800,
                    303 + style);
            System.out.printf("Coach follower heads-up, style %d: vs Hard %.1f, vs Medium %.1f, vs Easy %.1f bb/100%n",
                    style, hard.bbPer100()[0], medium.bbPer100()[0], easy.bbPer100()[0]);
            assertThat(hard.bbPer100()[0]).as("vs Hard style %d", style).isGreaterThan(-15);
            assertThat(medium.bbPer100()[0]).as("vs Medium style %d", style).isGreaterThan(0);
            assertThat(easy.bbPer100()[0]).as("vs Easy style %d", style).isGreaterThan(0);
        }
        List<BotPolicy> six = new ArrayList<>(List.of(new Follower()));
        for (int i = 0; i < 5; i++) {
            six.add(BotDifficulty.HARD.policy(20 + i * 15));
        }
        double[] w = BotMatch.play(six, 400, 9).bbPer100();
        System.out.printf("Coach follower against five Hard bots: %s%n", Arrays.toString(w));
        assertThat(w[0]).isGreaterThan(-15);
    }

    @Test
    void callsMoreOfAnEasyBotsMovesCostlyThanAHardBots() {
        Graded hard = new Graded(BotDifficulty.HARD.policy(50));
        Graded easy = new Graded(BotDifficulty.EASY.policy(50));
        Graded hard2 = new Graded(BotDifficulty.HARD.policy(50));
        Graded easy2 = new Graded(BotDifficulty.EASY.policy(50));
        BotMatch.play(List.of(hard, easy, hard2, easy2), 300, 5);
        System.out.printf("Verdicts: Hard %s %s, Easy %s %s%n", hard.verdicts, hard2.verdicts, easy.verdicts,
                easy2.verdicts);
        double hardCostly = (hard.costlyShare() + hard2.costlyShare()) / 2;
        double easyCostly = (easy.costlyShare() + easy2.costlyShare()) / 2;
        assertThat(easyCostly).isGreaterThan(hardCostly);
        assertThat(hardCostly).as("Hard's moves are rarely costly").isLessThan(0.1);
    }
}
