import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.util.function.IntConsumer;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.Timer;

/** One local attempt per client; the server gathers all four results. */
public class NetworkMiniGameFrame extends JFrame {
    private final JLabel title = new JLabel("", SwingConstants.CENTER);
    private final JLabel status = new JLabel("", SwingConstants.CENTER);
    private final JPanel buttons = new JPanel();
    private final IntConsumer submit;
    private final int gameId;
    private Timer timer;
    private long goTime;
    private int clicks;
    private boolean submitted;

    public NetworkMiniGameFrame(int round, int gameId, IntConsumer submit) {
        super("라운드 " + round + " 미니게임");
        this.gameId = gameId;
        this.submit = submit;
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setLayout(new BorderLayout(8, 8));
        add(title, BorderLayout.NORTH);
        add(status, BorderLayout.CENTER);
        add(buttons, BorderLayout.SOUTH);
        setSize(520, 250);
        setLocationRelativeTo(null);
        if (gameId == 1) reaction();
        else if (gameId == 2) rockPaperScissors();
        else bookFlip();
    }

    private void button(String label, Runnable action) {
        JButton button = new JButton(label);
        button.addActionListener(event -> action.run());
        buttons.add(button);
        buttons.revalidate();
        buttons.repaint();
    }

    private void clearButtons() {
        buttons.removeAll();
        buttons.revalidate();
        buttons.repaint();
    }

    private void reaction() {
        title.setText("수강 신청 순발력");
        status.setText("시작을 누르고 GO가 보이면 수강 신청을 누르세요.");
        button("시작", () -> {
            clearButtons();
            status.setText("READY");
            timer = new Timer(3000 + (int) (Math.random() * 3000), event -> {
                timer = null;
                goTime = System.nanoTime();
                status.setText("GO!");
                button("수강 신청", () -> finish((int) Math.min(100000,
                    (System.nanoTime() - goTime) / 1_000_000)));
            });
            timer.setRepeats(false);
            timer.start();
        });
    }

    private void rockPaperScissors() {
        title.setText("강의실 가위바위보");
        status.setText("하나를 고르세요. 네 명의 선택을 서버가 비교합니다.");
        buttons.setLayout(new GridLayout(1, 3, 8, 8));
        button("가위", () -> finish(0));
        button("바위", () -> finish(1));
        button("보", () -> finish(2));
    }

    private void bookFlip() {
        title.setText("전공책 빨리 넘기기");
        status.setText("시작을 누르고 10초 동안 책을 클릭하세요.");
        button("시작", () -> {
            clearButtons();
            clicks = 0;
            status.setText("넘긴 페이지: 0");
            button("책 넘기기", () -> status.setText("넘긴 페이지: " + ++clicks));
            timer = new Timer(10000, event -> {
                timer = null;
                finish(Math.min(clicks, 10000));
            });
            timer.setRepeats(false);
            timer.start();
        });
    }

    private void finish(int score) {
        if (submitted) return;
        submitted = true;
        clearButtons();
        status.setText("기록 " + score + (gameId == 1 ? "ms" : "")
            + " 제출 완료. 다른 플레이어를 기다리는 중...");
        submit.accept(score);
    }

    public void showWaiting(int count, int total) {
        if (submitted) status.setText("기록 제출 완료. " + count + "/" + total
            + "명 완료, 기다리는 중...");
    }

    public void showResults(String result) {
        if (timer != null) timer.stop();
        clearButtons();
        status.setText("<html><div style='text-align:center'>" + result + "</div></html>");
        button("보드로 돌아가기", this::dispose);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
    }

    public void stopGame() {
        if (timer != null) timer.stop();
        dispose();
    }
}
