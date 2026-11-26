import java.awt.GridLayout;

import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

public class MiniGames extends JFrame {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new MiniGames().setVisible(true));
    }

    public MiniGames() {
        super("공강파티 미니게임 연습");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        JPanel menu = new JPanel(new GridLayout(0, 1, 8, 8));
        menu.add(new JLabel("한 컴퓨터에서 플레이합니다. 리듬게임은 4인 동시 진행입니다."));
        addGame(menu, "수강 신청 순발력", () -> new ReactionGame(this));
        addGame(menu, "강의실 가위바위보", () -> new RockPaperScissorsGame(this));
        addGame(menu, "전공책 빨리 넘기기", () -> new BookFlipGame(this));
        addGame(menu, "강의실 열쇠 찾기", () -> new ClassroomKeyGame(this));
        addGame(menu, "캠퍼스 리듬게임", () -> new CampusRhythmGame(this));
        add(menu);

        setSize(520, 340);
        setLocationRelativeTo(null);
    }

    private void addGame(JPanel menu, String name, Runnable open) {
        JButton button = new JButton(name);
        button.addActionListener(event -> {
            setVisible(false);
            open.run();
        });
        menu.add(button);
    }
}
