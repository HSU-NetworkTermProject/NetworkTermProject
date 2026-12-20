import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.swing.*;

final class LobbyPresentation {
    private static final Path IMAGES = Path.of("assets", "ui");
    private static final BufferedImage PATTERN = load("cream-pattern.png");
    private static final BufferedImage MAP = load("campus-board-map.png");
    private static final List<PreviewTile> PREVIEW_TILES = loadPreviewTiles();

    private record PreviewTile(int x, int y, int radius, String description) {}
    private static final Icon[] LOBBY_AVATARS = {
        null, avatar("green"), avatar("cat"), avatar("boogi"), avatar("duo")
    };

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
        JComponent map = new JComponent() {
            private Rectangle imageBounds() {
                double scale = Math.min((double) getWidth() / MAP.getWidth(),
                    (double) getHeight() / MAP.getHeight());
                int width = (int) (MAP.getWidth() * scale);
                int height = (int) (MAP.getHeight() * scale);
                return new Rectangle((getWidth() - width) / 2, (getHeight() - height) / 2,
                    width, height);
            }

            @Override public String getToolTipText(MouseEvent event) {
                if (MAP == null) return null;
                Rectangle bounds = imageBounds();
                if (!bounds.contains(event.getPoint())) return null;
                // Tile measurements use the original 2048 × 2048 board.
                double x = (event.getX() - bounds.x) * 2048.0 / bounds.width;
                double y = (event.getY() - bounds.y) * 2048.0 / bounds.height;
                for (PreviewTile tile : PREVIEW_TILES) {
                    if (Point.distance(x, y, tile.x(), tile.y()) <= tile.radius() + 12)
                        return tile.description();
                }
                return null;
            }

            @Override protected void paintComponent(Graphics g) {
                if (MAP == null) return;
                Rectangle bounds = imageBounds();
                Graphics2D copy = (Graphics2D) g.create();
                copy.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                copy.drawImage(MAP, bounds.x, bounds.y, bounds.width, bounds.height, null);
                copy.dispose();
            }
        };
        ToolTipManager.sharedInstance().registerComponent(map);
        panel.add(map, BorderLayout.CENTER);
        panel.add(label("10라운드 · 트로피와 코인으로 순위 결정 · 칸에 마우스를 올려 설명 보기",
            Theme.BODY), BorderLayout.SOUTH);
        return panel;
    }

    private static List<PreviewTile> loadPreviewTiles() {
        Path board = Path.of("assets", "board");
        try {
            Map<String, String> descriptions = new HashMap<>();
            for (String row : Files.readAllLines(board.resolve("board_tiles_preset.csv")).stream().skip(1).toList()) {
                String[] fields = row.replace("\"", "").split(",");
                String description = switch (fields[2]) {
                    case "START" -> "출발 칸 · 모든 플레이어가 여기서 시작합니다.";
                    case "EVENT" -> "이벤트 칸 · 도착하면 이벤트 카드를 뽑습니다.";
                    case "PORTAL" -> "이동 칸 · 도착하면 짝이 되는 이동 칸으로 갑니다.";
                    case "SHOP" -> "상점 칸 · 도착하면 코인으로 아이템을 살 수 있습니다.";
                    case "FESTIVAL_HOLDING" -> "축제 칸 · 이벤트로 이동하며 주사위로 탈출을 시도합니다.";
                    default -> Boolean.parseBoolean(fields[3])
                        ? "트로피 후보 칸 · 활성화되면 지나갈 때도 트로피를 살 수 있습니다."
                        : "일반 칸 · 별도 효과 없이 이동합니다.";
                };
                descriptions.put(fields[0], fields[0] + "번 " + description);
            }
            return Files.readAllLines(board.resolve("board_tiles_measured.csv")).stream().skip(1)
                .map(row -> row.split(",", -1))
                .map(fields -> new PreviewTile(Integer.parseInt(fields[1]), Integer.parseInt(fields[2]),
                    Integer.parseInt(fields[3]), descriptions.get(fields[0])))
                .toList();
        } catch (IOException error) {
            System.err.println("Board preview: " + error.getMessage());
            return List.of();
        }
    }

    static JPanel playerCard(int seat, String name, int character, boolean host, boolean ready, boolean self) {
        JPanel row = new RoundedPanel(12, self ? new Color(224, 239, 255) : new Color(250, 251, 249));
        row.setLayout(new BorderLayout(10, 0));
        row.setBorder(Theme.padding(6, 9, 6, 9));
        Icon fullAvatar = character > 0 && character < LOBBY_AVATARS.length
            ? LOBBY_AVATARS[character] : null;
        JLabel avatar = new JLabel(fullAvatar == null ? Mascots.icon(character, 44) : fullAvatar);
        avatar.setPreferredSize(new Dimension(48, 48));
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

    private static Icon avatar(String name) {
        BufferedImage image = load("../trophy/" + name + ".png");
        if (image == null) return null;
        double scale = 46.0 / Math.max(image.getWidth(), image.getHeight());
        return new ImageIcon(image.getScaledInstance((int) Math.round(image.getWidth() * scale),
            (int) Math.round(image.getHeight() * scale), Image.SCALE_SMOOTH));
    }

    private static final BufferedImage TROPHY = load("../trophy/trophy.png");

    static JPanel balanceLine(int[] balance) {
        JPanel line = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
        line.setOpaque(false);
        JLabel coins = label("코인 " + (balance == null ? "–" : balance[0]), Theme.SMALL);
        coins.setIcon(new Icon() {
            public int getIconWidth() { return 16; }
            public int getIconHeight() { return 16; }
            public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D copy = (Graphics2D) g.create();
                copy.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                copy.setColor(new Color(0xB67517));
                copy.fillOval(x + 1, y + 1, 14, 14);
                copy.setColor(new Color(0xFFD35B));
                copy.fillOval(x + 2, y + 1, 12, 12);
                copy.setColor(new Color(0xA86314));
                copy.drawOval(x + 4, y + 3, 8, 8);
                copy.dispose();
            }
        });
        JLabel trophies = label("트로피 " + (balance == null ? "–" : balance[1]), Theme.SMALL);
        if (TROPHY != null) trophies.setIcon(TROPHY_ICON);
        line.add(coins);
        line.add(trophies);
        return line;
    }

    private static final Icon TROPHY_ICON = TROPHY == null ? null
        : new ImageIcon(TROPHY.getScaledInstance(16, 16, Image.SCALE_SMOOTH));
}
