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
    }
}
