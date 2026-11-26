import java.awt.GridLayout;

import javax.swing.Timer;

public class BookFlipGame extends MiniGameFrame {
    private int player;
    private int clicks;
    private final long[] records = new long[4];

    public BookFlipGame(MiniGames menu) {
        super(menu, "전공책 빨리 넘기기");
        nextPlayer();
        setVisible(true);
    }

    private void nextPlayer() {
        title.setText("전공책 빨리 넘기기 - 참가자 " + (player + 1));
        status.setText("시작을 누르고 10초 동안 책을 클릭하세요.");
        choices.removeAll();
        choices.setLayout(new GridLayout(1, 1));
        addButton("시작", () -> {
            clicks = 0;
            status.setText("넘긴 페이지: 0");
            choices.removeAll();
            addButton("책 넘기기", () -> status.setText("넘긴 페이지: " + ++clicks));
            refresh();

            timer = new Timer(10000, event -> {
                timer = null;
                records[player] = clicks;
                player++;
                if (player == records.length) showResult();
                else showNextButton();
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
        title.setText("책 넘기기 결과");
        StringBuilder result = new StringBuilder("<html><div style='text-align:center'>");
        for (int i = 0; i < records.length; i++) {
            result.append("참가자 ").append(i + 1).append(": ").append(records[i])
                  .append("회 / ").append(rank(records, i, true)).append("위<br>");
        }
        status.setText(result.append("</div></html>").toString());
        showMenuButton();
    }
}
