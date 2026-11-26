final class MiniGameRanking {
    private static final int[] REWARDS = { 50, 40, 30, 20 };

    private MiniGameRanking() {}

    static int[] ranks(int gameId, int[] scores) {
        int[] results = new int[scores.length];
        for (int i = 0; i < scores.length; i++) {
            int rank = 1;
            for (int j = 0; j < scores.length; j++) {
                if (i != j && better(gameId, scores, j, i)) rank++;
            }
            results[i] = rank;
        }
        return results;
    }

    static int reward(int rank) {
        return REWARDS[rank - 1];
    }

    static int rpsWins(int[] choices, int player) {
        int wins = 0;
        for (int i = 0; i < choices.length; i++) {
            if (i != player && (choices[player] - choices[i] + 3) % 3 == 1) wins++;
        }
        return wins;
    }

    private static boolean better(int gameId, int[] scores, int first, int second) {
        if (gameId == 2) return rpsWins(scores, first) > rpsWins(scores, second);
        if (gameId == 1 || gameId == 4) return scores[first] < scores[second];
        return scores[first] > scores[second];
    }
}
