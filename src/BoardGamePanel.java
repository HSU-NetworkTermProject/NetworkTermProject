import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.JPanel;

/** Board view for the copied client. The server remains authoritative for positions. */
public class BoardGamePanel extends JPanel {
    private static final Color[] PLAYER_COLORS = {
        new Color(231, 76, 60), new Color(0, 150, 190),
        new Color(244, 143, 39), new Color(156, 75, 191)
    };
    private final Map<Integer, int[]> positions = new HashMap<>();
    private final Map<Integer, Integer> players = new HashMap<>();
    private BufferedImage board;
    private Integer trophyTile;
    private Integer focusedPlayerId;
    private int[] choiceTargets = new int[0];

    public BoardGamePanel() {
        setPreferredSize(new Dimension(680, 680));
        try {
            List<String> rows = Files.readAllLines(Path.of("assets/board/board_tiles_measured.csv"));
            for (int i = 1; i < rows.size(); i++) {
                String[] f = rows.get(i).replace("\"", "").split(",", -1);
                positions.put(Integer.parseInt(f[0]),
                        new int[] {Integer.parseInt(f[1]), Integer.parseInt(f[2])});
            }
            board = RenderBoardTiles.render(
                Path.of("assets/board/board_arrows_clockwise.png"),
                Path.of("assets/board/board_tiles_measured.csv"),
                Path.of("assets/board/board_tiles_preset.csv"), false);
        } catch (Exception error) {
            System.err.println("Board load failed: " + error.getMessage());
        }
    }

    public void setPlayerTile(int playerId, int tileId) {
        if (positions.containsKey(tileId)) players.put(playerId, tileId);
        repaint();
    }

    public void removePlayer(int playerId) {
        players.remove(playerId);
        if (focusedPlayerId != null && focusedPlayerId == playerId) focusedPlayerId = null;
        repaint();
    }

    public void focusPlayer(int playerId) {
        focusedPlayerId = playerId;
        repaint();
    }

    public void clearFocus() {
        focusedPlayerId = null;
        repaint();
    }

    public void clearGame() {
        players.clear();
        trophyTile = null;
        focusedPlayerId = null;
        choiceTargets = new int[0];
        repaint();
    }

    public void setTrophyTile(Integer tileId) {
        trophyTile = tileId;
        repaint();
    }

    public void showChoices(int[] targets) {
        choiceTargets = targets.clone();
        repaint();
    }

    public void clearChoices() {
        choiceTargets = new int[0];
        repaint();
    }

    @Override protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int side = Math.min(getWidth(), getHeight());
        int left = (getWidth() - side) / 2;
        int top = (getHeight() - side) / 2;
        if (board == null) {
            g.setColor(Color.DARK_GRAY);
            g.drawString("보드 이미지를 읽지 못했습니다.", 20, 30);
            g.dispose();
            return;
        }
        int sourceSide = focusedPlayerId != null && players.containsKey(focusedPlayerId)
            ? (int) Math.round(2048 / 1.7) : 2048;
        int sourceX = 0, sourceY = 0;
        if (sourceSide < 2048) {
            int[] center = positions.get(players.get(focusedPlayerId));
            sourceX = clamp(center[0] - sourceSide / 2, 0, 2048 - sourceSide);
            sourceY = clamp(center[1] - sourceSide / 2, 0, 2048 - sourceSide);
        }
        g.drawImage(board, left, top, left + side, top + side,
            sourceX, sourceY, sourceX + sourceSide, sourceY + sourceSide, null);
        double scale = side / (double) sourceSide;

        for (int i = 0; i < choiceTargets.length; i++) {
            int[] p = positions.get(choiceTargets[i]);
            if (p == null) continue;
            int x = left + (int) Math.round((p[0] - sourceX) * scale);
            int y = top + (int) Math.round((p[1] - sourceY) * scale);
            int size = Math.max(18, side / 28);
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(7));
            g.drawLine(x, y - size * 2, x, y - size / 2);
            g.setColor(i == 0 ? new Color(0, 110, 220) : new Color(220, 55, 65));
            g.setStroke(new BasicStroke(4));
            g.drawLine(x, y - size * 2, x, y - size / 2);
            Polygon arrow = new Polygon(
                new int[] {x - size / 2, x + size / 2, x},
                new int[] {y - size, y - size, y}, 3);
            g.fillPolygon(arrow);
            g.setFont(new Font("SansSerif", Font.BOLD, size));
            g.drawString(Integer.toString(i + 1), x + size / 2, y - size);
        }

        if (trophyTile != null && positions.containsKey(trophyTile)) {
            int[] p = positions.get(trophyTile);
            int x = left + (int) Math.round((p[0] + 35 - sourceX) * scale);
            int y = top + (int) Math.round((p[1] - 36 - sourceY) * scale);
            star(g, x, y, Math.max(10, side / 65));
        }
        for (Map.Entry<Integer, Integer> entry : players.entrySet()) {
            int id = entry.getKey();
            int[] p = positions.get(entry.getValue());
            int offsetX = id % 2 == 0 ? 18 : -18;
            int offsetY = id <= 2 ? -18 : 18;
            int x = left + (int) Math.round((p[0] + offsetX - sourceX) * scale);
            int y = top + (int) Math.round((p[1] + offsetY - sourceY) * scale);
            int radius = Math.max(10, side / 70);
            g.setColor(Color.WHITE);
            g.fillOval(x - radius - 2, y - radius - 2, radius * 2 + 4, radius * 2 + 4);
            g.setColor(PLAYER_COLORS[(id - 1) % PLAYER_COLORS.length]);
            g.fillOval(x - radius, y - radius, radius * 2, radius * 2);
            g.setColor(Color.BLACK);
            g.setFont(new Font("SansSerif", Font.BOLD, Math.max(11, radius)));
            String label = Integer.toString(id);
            g.drawString(label, x - g.getFontMetrics().stringWidth(label) / 2, y + 4);
        }
        g.dispose();
    }

    private static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }

    private static void star(Graphics2D g, int x, int y, int radius) {
        Polygon shape = new Polygon();
        for (int i = 0; i < 10; i++) {
            double angle = -Math.PI / 2 + i * Math.PI / 5;
            int r = i % 2 == 0 ? radius : radius / 2;
            shape.addPoint(x + (int) Math.round(r * Math.cos(angle)),
                    y + (int) Math.round(r * Math.sin(angle)));
        }
        g.setColor(new Color(255, 220, 50));
        g.fillPolygon(shape);
        g.setColor(new Color(92, 58, 0));
        g.setStroke(new BasicStroke(2));
        g.drawPolygon(shape);
    }
}
