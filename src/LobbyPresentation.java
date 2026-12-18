import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import javax.swing.*;

final class LobbyPresentation {
    private static final Path IMAGES = Path.of("assets", "ui");
    private static final BufferedImage PATTERN = load("cream-pattern.png");
    private static final BufferedImage MAP = load("campus-board-map.png");

    private LobbyPresentation() {}

    private static BufferedImage load(String filename) {
        try {
            return ImageIO.read(IMAGES.resolve(filename).toFile());
        } catch (IOException error) {
            System.err.println("UI image: " + error.getMessage());
            return null;
        }
    }

    static JPanel background() {
        JPanel panel = new JPanel(new BorderLayout(16, 16)) {
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                if (PATTERN != null) g.drawImage(PATTERN, 0, 0, getWidth(), getHeight(), null);
            }
        };
        panel.setBackground(Theme.BACKGROUND);
        panel.setBorder(Theme.padding(16, 24, 16, 24));
        return panel;
    }

    static JPanel card(LayoutManager layout) {
        JPanel panel = new RoundedPanel();
        panel.setLayout(layout);
        panel.setBorder(Theme.padding(14, 14, 14, 14));
        return panel;
    }

    static JLabel label(String text, Font font) {
        JLabel label = new JLabel(text);
        label.setFont(font);
        label.setForeground(Theme.INK);
        return label;
    }

    static JPanel preview() {
        JPanel panel = card(new BorderLayout(0, 8));
        panel.add(label("메인 캠퍼스", Theme.TITLE), BorderLayout.NORTH);
        panel.add(new JComponent() {
            @Override protected void paintComponent(Graphics g) {
                if (MAP == null || getWidth() <= 0 || getHeight() <= 0) return;
                double scale = Math.min((double) getWidth() / MAP.getWidth(),
                    (double) getHeight() / MAP.getHeight());
                int width = (int) (MAP.getWidth() * scale);
                int height = (int) (MAP.getHeight() * scale);
                Graphics2D copy = (Graphics2D) g.create();
                copy.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                copy.drawImage(MAP, (getWidth() - width) / 2, (getHeight() - height) / 2,
                    width, height, null);
                copy.dispose();
            }
        }, BorderLayout.CENTER);
        panel.add(label("10라운드 · 트로피와 코인으로 최종 순위 결정", Theme.BODY), BorderLayout.SOUTH);
        return panel;
    }

    static JPanel playerCard(int seat, String name, int character, boolean host, boolean ready, boolean self) {
        JPanel row = new RoundedPanel(12, self ? new Color(224, 239, 255) : new Color(250, 251, 249));
        row.setLayout(new BorderLayout(10, 0));
        row.setBorder(Theme.padding(6, 9, 6, 9));
        JLabel avatar = new JLabel(Mascots.icon(character, 44));
        avatar.setPreferredSize(new Dimension(44, 44));
        row.add(avatar, BorderLayout.WEST);
        JLabel player = label(seat + "번", Theme.BOLD);
        player.putClientProperty("html.disable", true);
        player.setText(seat + "번  " + (name == null ? "빈자리" : name)
            + (self ? " (나)" : "") + (host ? " (방장)" : ""));
        if (name == null) player.setForeground(Theme.MUTED);
        row.add(player, BorderLayout.CENTER);
        if (ready) {
            JLabel status = label("준비 완료", Theme.BOLD);
            status.setForeground(Theme.GREEN.darker());
            row.add(status, BorderLayout.EAST);
        } else if (name != null) {
            row.add(label("대기 중", Theme.SMALL), BorderLayout.EAST);
        }
        return row;
    }

    static JLabel mascotLine(String text, int character, int size) {
        JLabel label = label("", Theme.BOLD);
        label.putClientProperty("html.disable", true);
        label.setText(text);
        label.setIcon(Mascots.icon(character, size));
        label.setIconTextGap(10);
        return label;
    }
}
