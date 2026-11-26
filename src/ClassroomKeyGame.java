import java.awt.GridLayout;
import java.util.Arrays;
import java.util.Random;
import javax.swing.JButton;
import javax.swing.JPanel;

public class ClassroomKeyGame extends MiniGameFrame {
    private static final String[] ROOMS = { "강의실 A", "강의실 B", "강의실 C" };
    private final Random random = new Random();
    private final int[] ranks = new int[4];
    private int[] answers;
    private boolean[] opened, used;
    private boolean[][] failed;
    private int player, passed, room, key;

    public ClassroomKeyGame(MiniGames menu) {
        super(menu, "강의실 열쇠 찾기");
        setSize(740, 350);
        setLocationRelativeTo(menu);
        restart();
        setVisible(true);
    }

    static int[] generateAnswers(Random random) {
        int[] keys = { 0, 1, 2, 3, 4, 5 };
        for (int i = 0; i < ROOMS.length; i++) {
            int pick = i + random.nextInt(keys.length - i);
            int previous = keys[i];
            keys[i] = keys[pick];
            keys[pick] = previous;
        }
        return Arrays.copyOf(keys, ROOMS.length);
    }

    static boolean matches(int[] answers, int room, int key) {
        return answers[room] == key;
    }

    static int nextActive(int[] ranks, int player) {
        for (int offset = 1; offset <= ranks.length; offset++) {
            int candidate = (player + offset) % ranks.length;
            if (ranks[candidate] == 0) return candidate;
        }
        return -1;
    }

    static boolean finishIfLast(int[] ranks, int player) {
        int remaining = nextActive(ranks, player);
        if (remaining < 0 || nextActive(ranks, remaining) != remaining) return false;
        ranks[remaining] = ranks.length;
        return true;
    }

    private void restart() {
        answers = generateAnswers(random);
        opened = new boolean[3];
        used = new boolean[6];
        failed = new boolean[3][6];
        Arrays.fill(ranks, 0);
        player = passed = 0;
        startTurn();
    }

    private void startTurn() {
        room = key = -1;
        showTurn();
    }

    private void showTurn() {
        title.setText("강의실 열쇠 찾기 - 참가자 " + (player + 1));
        status.setText(room < 0 ? "아직 열리지 않은 강의실을 고르세요."
                : ROOMS[room] + (key < 0 ? " / 열쇠를 고르세요." : " / 열쇠 " + (key + 1)));
        choices.removeAll();
        choices.setLayout(new GridLayout(3, 1, 6, 6));
        JPanel roomButtons = new JPanel(new GridLayout(1, 3, 6, 0));
        JPanel keyButtons = new JPanel(new GridLayout(1, 6, 6, 0));
        for (int i = 0; i < ROOMS.length; i++) {
            final int pick = i;
            JButton button = new JButton(ROOMS[i] + (opened[i] ? " (열림)" : i == room ? " ✓" : ""));
            button.setEnabled(!opened[i]);
            button.addActionListener(event -> {
                room = pick;
                key = -1;
                showTurn();
            });
            roomButtons.add(button);
        }
        for (int i = 0; i < used.length; i++) {
            final int pick = i;
            boolean tried = room >= 0 && failed[room][i];
            JButton button = new JButton("열쇠 " + (i + 1)
                    + (used[i] ? " (사용)" : tried ? " (실패)" : i == key ? " ✓" : ""));
            button.setEnabled(room >= 0 && !used[i] && !tried);
            button.addActionListener(event -> {
                key = pick;
                showTurn();
            });
            keyButtons.add(button);
        }
        choices.add(roomButtons);
        choices.add(keyButtons);
        JButton attempt = new JButton("열쇠 사용");
        attempt.setEnabled(key >= 0);
        attempt.addActionListener(event -> attempt());
        choices.add(attempt);
        refresh();
    }

    private void attempt() {
        if (room < 0 || key < 0 || opened[room] || used[key] || failed[room][key]) return;
        boolean correct = matches(answers, room, key);
        if (correct) {
            opened[room] = used[key] = true;
            ranks[player] = ++passed;
        } else {
            failed[room][key] = true;
        }
        if (finishIfLast(ranks, player)) {
            showResult();
            return;
        }
        player = nextActive(ranks, player);
        room = key = -1;
        status.setText((correct ? "통과!" : "이 조합은 맞지 않습니다.")
                + " 참가자 " + (player + 1) + "에게 화면을 넘기세요.");
        choices.removeAll();
        choices.setLayout(new GridLayout(1, 1));
        addButton("다음 참가자", this::startTurn);
        refresh();
    }

    private void showResult() {
        title.setText("강의실 열쇠 찾기 결과");
        StringBuilder result = new StringBuilder("<html><div style='text-align:center'>");
        for (int i = 0; i < ranks.length; i++) {
            result.append("참가자 ").append(i + 1).append(" / ").append(ranks[i])
                  .append(ranks[i] == ranks.length ? "위 · 미통과<br>" : "위 · 통과<br>");
        }
        status.setText(result.append("</div></html>").toString());
        choices.removeAll();
        choices.setLayout(new GridLayout(1, 2, 8, 8));
        addButton("다시 하기", this::restart);
        addButton("미니게임 선택", this::backToMenu);
        refresh();
    }
}
