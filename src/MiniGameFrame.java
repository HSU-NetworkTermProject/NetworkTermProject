import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.Timer;

abstract class MiniGameFrame extends JFrame {
    protected final JLabel title = new JLabel("", SwingConstants.CENTER);
    protected final JLabel status = new JLabel("", SwingConstants.CENTER);
    protected final JPanel choices = new JPanel();
    protected Timer timer;
    private final MiniGames menu;

    MiniGameFrame(MiniGames menu, String name) {
        super(name);
        this.menu = menu;
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                backToMenu();
            }
        });
        setLayout(new BorderLayout(10, 10));
        title.setFont(title.getFont().deriveFont(Font.BOLD, 22f));
        status.setFont(status.getFont().deriveFont(16f));
        add(title, BorderLayout.NORTH);
        add(status, BorderLayout.CENTER);
        add(choices, BorderLayout.SOUTH);
        setSize(560, 300);
        setLocationRelativeTo(null);
    }

    protected void addButton(String text, Runnable action) {
        JButton button = new JButton(text);
        button.addActionListener(event -> action.run());
        choices.add(button);
    }

    protected void showMenuButton() {
        choices.removeAll();
        choices.setLayout(new GridLayout(1, 1));
        addButton("미니게임 선택", this::backToMenu);
        refresh();
    }

    protected void backToMenu() {
        if (timer != null) timer.stop();
        dispose();
        menu.setVisible(true);
    }

    protected void refresh() {
        choices.revalidate();
        choices.repaint();
    }

    // 같은 기록에는 같은 순위를 준다.
    static int rank(long[] scores, int playerIndex, boolean higherWins) {
        int rank = 1;
        for (long score : scores) {
            if (higherWins ? score > scores[playerIndex] : score < scores[playerIndex]) rank++;
        }
        return rank;
    }
}
