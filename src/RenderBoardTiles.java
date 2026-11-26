import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/** Covers original tile artwork and draws colors/events from the board CSV. */
public class RenderBoardTiles {
    private record Tile(int id, int x, int y, int radius, String color, String event) { }

    public static void main(String[] args) throws Exception {
        Path imagePath = Path.of(args.length > 0 ? args[0] : "assets/board/board_arrows_clockwise.png");
        Path routesPath = Path.of(args.length > 1 ? args[1] : "assets/board/board_tiles_measured.csv");
        Path tilesPath = Path.of(args.length > 2 ? args[2] : "assets/board/board_tiles_preset.csv");
        Path outputPath = Path.of(args.length > 3 ? args[3] : "assets/board/board_colored_preview.png");
        boolean showLabels = args.length > 4 && args[4].equals("--labels");
        ImageIO.write(render(imagePath, routesPath, tilesPath, showLabels), "png", outputPath.toFile());
        System.out.println(outputPath.toAbsolutePath());
    }

    public static BufferedImage render(Path imagePath, Path routesPath, Path tilesPath,
            boolean showLabels) throws Exception {
        BufferedImage background = ImageIO.read(imagePath.toFile());
        if (background == null || background.getWidth() != 2048 || background.getHeight() != 2048) {
            throw new IllegalArgumentException("Expected a 2048x2048 board image");
        }

        Map<Integer, int[]> positions = new HashMap<>();
        List<String> routes = Files.readAllLines(routesPath);
        boolean measured = routes.get(0).contains("innerRadius");
        for (int i = 1; i < routes.size(); i++) {
            String[] field = routes.get(i).replace("\"", "").split(",", -1);
            positions.put(Integer.parseInt(field[0]),
                    new int[] {Integer.parseInt(field[1]), Integer.parseInt(field[2]),
                            measured ? Integer.parseInt(field[3]) : 44});
        }
        List<String> config = syncEvents(tilesPath);
        BufferedImage result = new BufferedImage(2048, 2048, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = result.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.drawImage(background, 0, 0, null);
        for (int i = 1; i < config.size(); i++) {
            String[] field = config.get(i).replace("\"", "").split(",", -1);
            int id = Integer.parseInt(field[0]);
            int[] xy = positions.get(id);
            if (xy == null) throw new IllegalArgumentException("Unknown tile ID: " + id);
            drawTile(g, new Tile(id, xy[0], xy[1], xy[2], field[1].trim(), field[2].trim()), showLabels);
        }
        g.dispose();
        return result;
    }

    private static void drawTile(Graphics2D g, Tile tile, boolean showLabels) {
        int x = tile.x(), y = tile.y();
        int radius = tile.radius();
        if (tile.id() == 30) {
            g.setColor(new Color(255, 250, 235));
            g.fillOval(x - 53, y - 53, 106, 106);
            g.setColor(new Color(85, 65, 49));
            g.setStroke(new BasicStroke(4));
            g.drawOval(x - 53, y - 53, 106, 106);
            radius = 48;
        } else {
            // Cover the original icon and leave an even cream margin around the new fill.
            int maskRadius = radius + 8;
            g.setColor(new Color(255, 245, 223));
            g.fillOval(x - maskRadius, y - maskRadius, maskRadius * 2, maskRadius * 2);
            g.setColor(new Color(85, 65, 49));
            g.setStroke(new BasicStroke(2));
            g.drawOval(x - maskRadius, y - maskRadius, maskRadius * 2, maskRadius * 2);
        }
        if (!tile.color().isEmpty()) {
            Color color = presetColor(tile.color());
            g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 220));
            g.fillOval(x - radius, y - radius, radius * 2, radius * 2);
        }
        if (!showLabels) return;
        String label = tile.event().equals("FESTIVAL_HOLDING") ? "FESTIVAL" : tile.event();
        String displayId = tile.id() == 30 ? "F" : Integer.toString(tile.id());
        g.setColor(Color.BLACK);
        g.setFont(new Font("SansSerif", Font.BOLD, label.isEmpty() ? 26 : 20));
        if (label.isEmpty()) {
            centered(g, displayId, x, y + 9);
        } else {
            centered(g, displayId, x, y - 7);
            g.setFont(new Font("SansSerif", Font.BOLD, 13));
            centered(g, label, x, y + 20);
        }
    }

    private static void centered(Graphics2D g, String text, int x, int baseline) {
        FontMetrics metrics = g.getFontMetrics();
        g.drawString(text, x - metrics.stringWidth(text) / 2, baseline);
    }

    private static Color presetColor(String value) {
        return switch (value.toUpperCase()) {
            case "START" -> new Color(255, 245, 210);
            case "EVENT" -> new Color(239, 68, 68);
            case "PORTAL" -> new Color(250, 204, 21);
            case "SHOP" -> new Color(34, 197, 94);
            case "FESTIVAL_ENTRY" -> new Color(168, 85, 247);
            case "FESTIVAL_HOLDING" -> new Color(139, 92, 246);
            case "BLUE" -> new Color(59, 130, 246);
            case "ISLAND" -> new Color(100, 116, 139);
            default -> Color.decode(value);
        };
    }

    /** Keep the CSV event column in sync when a named color preset changes. */
    private static List<String> syncEvents(Path path) throws Exception {
        List<String> lines = Files.readAllLines(path);
        if (lines.isEmpty() || !lines.get(0).replace("\uFEFF", "").replace("\"", "")
                .equals("id,colorPreset,event,trophyCandidate")) return lines;
        List<String> updated = new ArrayList<>(lines);
        boolean changed = false;
        for (int i = 1; i < lines.size(); i++) {
            String[] field = lines.get(i).replace("\"", "").split(",", -1);
            if (field.length != 4) throw new IllegalArgumentException("Invalid CSV row: " + (i + 1));
            String preset = field[1].trim().toUpperCase();
            if (isNamedPreset(preset) && !field[2].trim().equals(preset)) {
                updated.set(i, "\"" + field[0] + "\",\"" + preset + "\",\""
                        + preset + "\",\"" + field[3] + "\"");
                changed = true;
            }
        }
        if (changed) {
            Files.write(path, updated);
            System.out.println("Updated event values to match colorPreset in " + path);
        }
        return updated;
    }

    private static boolean isNamedPreset(String value) {
        return switch (value) {
            case "START", "EVENT", "PORTAL", "SHOP", "FESTIVAL_ENTRY",
                    "FESTIVAL_HOLDING", "BLUE" -> true;
            default -> false;
        };
    }
}
