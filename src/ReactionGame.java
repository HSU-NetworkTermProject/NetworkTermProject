import java.awt.GridLayout;

import javax.swing.Timer;

public class ReactionGame extends MiniGameFrame {
    private int player;
    private long goTime;
    private final long[] times = new long[4];

    public ReactionGame(MiniGames menu) {
        super(menu, "수강 신청 순발력");
        nextPlayer();
        setVisible(true);
    }

    private void nextPlayer() {
        title.setText("수강 신청 순발력 - 참가자 " + (player + 1));
        status.setText("시작을 누르면 약 5초 뒤 GO가 표시됩니다.");
        choices.removeAll();
        choices.setLayout(new GridLayout(1, 1));
        addButton("시작", () -> {
            status.setText("READY");
            choices.removeAll();
            refresh();

            timer = new Timer(5000, event -> {
                timer = null;
                goTime = System.nanoTime();
                status.setText("GO!");
                addButton("수강 신청", () -> {
                    times[player] = (System.nanoTime() - goTime) / 1_000_000;
                    player++;
                    if (player == times.length) showResult();
                    else showNextButton();
                });
                refresh();
            });
            timer.setRepeats(false);
            timer.start();
        });
        refresh();
    }

    private void showNextButton() {
        choices.removeAll();
        status.setText("다음 참가자가 준비되면 시작하세요.");
        addButton("다음 참가자", this::nextPlayer);
        refresh();
    }

    private void showResult() {
        title.setText("수강 신청 결과");
        StringBuilder result = new StringBuilder("<html><div style='text-align:center'>");
        for (int i = 0; i < times.length; i++) {
            result.append("참가자 ").append(i + 1).append(": ").append(times[i])
                  .append("ms / ").append(rank(times, i, false)).append("위<br>");
        }
        status.setText(result.append("</div></html>").toString());
        showMenuButton();
    }
}
