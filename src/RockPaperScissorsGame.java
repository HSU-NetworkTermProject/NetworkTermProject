import java.awt.GridLayout;

public class RockPaperScissorsGame extends MiniGameFrame {
    private static final String[] NAMES = { "가위", "바위", "보" };
    private final int[] selected = new int[2];
    private int player;

    public RockPaperScissorsGame(MiniGames menu) {
        super(menu, "강의실 가위바위보");
        nextPlayer();
        setVisible(true);
    }

    private void nextPlayer() {
        title.setText("강의실 가위바위보 - 참가자 " + (player + 1));
        status.setText("다른 참가자가 보지 않을 때 선택하세요.");
        choices.removeAll();
        choices.setLayout(new GridLayout(1, 3, 8, 8));
        for (int choice = 0; choice < NAMES.length; choice++) {
            final int picked = choice;
            addButton(NAMES[choice], () -> {
                selected[player] = picked;
                player++;
                if (player == 2) {
                    showResult();
                } else {
                    choices.removeAll();
                    status.setText("선택 완료. 다음 참가자에게 화면을 넘기세요.");
                    addButton("다음 참가자", this::nextPlayer);
                    refresh();
                }
            });
        }
        refresh();
    }

    private void showResult() {
        int outcome = winner(selected[0], selected[1]);
        String result = outcome == 0 ? "무승부" : "참가자 " + outcome + " 승리";
        title.setText("가위바위보 결과");
        status.setText("참가자 1: " + NAMES[selected[0]] + " / 참가자 2: "
                + NAMES[selected[1]] + " / " + result);
        choices.removeAll();
        choices.setLayout(new GridLayout(1, 2, 8, 8));
        addButton("다시 하기", () -> {
            player = 0;
            nextPlayer();
        });
        addButton("미니게임 선택", this::backToMenu);
        refresh();
    }

    // 0은 무승부, 1과 2는 승리한 참가자 번호다.
    static int winner(int first, int second) {
        int difference = (first - second + 3) % 3;
        return difference == 0 ? 0 : difference == 1 ? 1 : 2;
    }
}
