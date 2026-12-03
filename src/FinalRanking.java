final class FinalRanking {
    private FinalRanking() {}

    static int[] ranks(int[] trophies, int[] coins) {
        int[] ranks = new int[trophies.length];
        for (int i = 0; i < trophies.length; i++) {
            int rank = 1;
            for (int j = 0; j < trophies.length; j++) {
                if (trophies[j] > trophies[i]
                        || (trophies[j] == trophies[i] && coins[j] > coins[i])) rank++;
            }
            ranks[i] = rank;
        }
        return ranks;
    }
}
