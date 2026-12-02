import java.util.Arrays;
import java.util.Random;

public class MiniGamesCheck {
    public static void main(String[] args) {
        long[] clicks = { 12, 20, 12, 5 };
        assert MiniGameFrame.rank(clicks, 1, true) == 1;
        assert MiniGameFrame.rank(clicks, 0, true) == 2;
        assert MiniGameFrame.rank(clicks, 2, true) == 2;

        long[] reactionTimes = { 250, 180, 180, 400 };
        assert MiniGameFrame.rank(reactionTimes, 1, false) == 1;
        assert MiniGameFrame.rank(reactionTimes, 2, false) == 1;
        assert MiniGameFrame.rank(reactionTimes, 3, false) == 4;

        assert RockPaperScissorsGame.winner(0, 0) == 0;
        assert RockPaperScissorsGame.winner(0, 2) == 1;
        assert RockPaperScissorsGame.winner(0, 1) == 2;

        checkClassroomKeys();
        checkRhythm();
        checkRewards();
    }

    private static void checkClassroomKeys() {
        int[] fixed = { 3, 1, 5 };
        assert ClassroomKeyGame.matches(fixed, 0, 3);
        assert !ClassroomKeyGame.matches(fixed, 0, 1);
        Random random = new Random(42);
        for (int i = 0; i < 100; i++) {
            int[] answers = ClassroomKeyGame.generateAnswers(random);
            assert answers.length == 3;
            assert Arrays.stream(answers).distinct().count() == 3;
            assert Arrays.stream(answers).allMatch(key -> key >= 0 && key < 6);
        }
        int[] ranks = { 1, 0, 2, 0 };
        assert ClassroomKeyGame.nextActive(ranks, 1) == 3;
        assert ClassroomKeyGame.nextActive(ranks, 3) == 1;
        assert !ClassroomKeyGame.finishIfLast(ranks, 2);
        ranks[3] = 3;
        assert ClassroomKeyGame.finishIfLast(ranks, 3);
        assert ranks[1] == 4;
        assert ClassroomKeyGame.nextActive(ranks, 3) == -1;
    }

    private static void checkRhythm() {
        checkJudgment(CampusRhythmGame.Judgment.PERFECT, 0, 80_000_000);
        checkJudgment(CampusRhythmGame.Judgment.GOOD, 80_000_001, 150_000_000, 250_000_000);
        checkJudgment(CampusRhythmGame.Judgment.BAD, 250_000_001, 251_000_000, 900_000_000);
        int[] lanes = new int[4];
        int[] previous = new int[4];
        for (CampusRhythmGame.Note note : CampusRhythmGame.makeChart()) {
            assert note.time() % 250 == 0;
            assert note.time() - previous[note.lane()] > 500;
            assert note.time() + 250 <= 15_000;
            previous[note.lane()] = note.time();
            lanes[note.lane()]++;
        }
        assert Arrays.equals(lanes, new int[] { 8, 8, 8, 8 });
        int[] players = { 1, 2, 3, 4 };
        CampusRhythmGame.shufflePlayers(players, new Random(42));
        assert Arrays.equals(Arrays.stream(players).sorted().toArray(), new int[] { 1, 2, 3, 4 });
        assert CampusRhythmGame.rankingScore(new int[] { 2, 0, 6 }, 8)
                > CampusRhythmGame.rankingScore(new int[] { 1, 7, 0 }, 8);
        assert CampusRhythmGame.rankingScore(new int[] { 2, 3, 3 }, 8)
                > CampusRhythmGame.rankingScore(new int[] { 2, 2, 4 }, 8);
        long[] scores = { 1700, 2400, 2400, 400 };
        assert MiniGameFrame.rank(scores, 0, true) == 3;
        assert MiniGameFrame.rank(scores, 1, true) == 1;
        assert MiniGameFrame.rank(scores, 2, true) == 1;
        assert MiniGameFrame.rank(scores, 3, true) == 4;
    }

    private static void checkJudgment(CampusRhythmGame.Judgment expected, long... deltas) {
        for (long delta : deltas) {
            assert CampusRhythmGame.judge(delta) == expected;
            assert CampusRhythmGame.judge(-delta) == expected;
        }
    }

    private static void checkRewards() {
        assert Arrays.equals(MiniGameRanking.ranks(3, new int[] { 10, 10, 7, 3 }),
                new int[] { 1, 1, 3, 4 });
        assert Arrays.equals(MiniGameRanking.ranks(3, new int[] { 10, 10, 10, 3 }),
                new int[] { 1, 1, 1, 4 });
        assert Arrays.equals(MiniGameRanking.ranks(4, new int[] { 3, 5, 3, 8 }),
                new int[] { 1, 3, 1, 4 });
        assert Arrays.equals(MiniGameRanking.ranks(1, new int[] { 250, 180, 180, 400 }),
                new int[] { 3, 1, 1, 4 });
        assert MiniGameRanking.reward(1) == 50;
        assert MiniGameRanking.reward(4) == 20;
        assert Arrays.equals(FinalRanking.ranks(
            new int[] {2, 1, 2, 0}, new int[] {50, 500, 80, 900}),
            new int[] {2, 3, 1, 4});
        assert Arrays.equals(FinalRanking.ranks(
            new int[] {1, 1, 0, 1}, new int[] {100, 100, 900, 50}),
            new int[] {1, 1, 4, 3});
    }
}
