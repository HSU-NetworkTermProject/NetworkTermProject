import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.JComboBox;
import javax.swing.JCheckBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/** Click a tile, then choose its preset. Changes are saved and previewed immediately. */
public class BoardTileEditor {
    private static final Path BOARD_DIR = Path.of("assets", "board");
    private static final Path ROUTES = BOARD_DIR.resolve("board_tiles_measured.csv");
    private static final Path CONFIG = BOARD_DIR.resolve("board_tiles_preset.csv");
    private static final String[] PRESETS = {
        "BLUE", "EVENT", "PORTAL", "SHOP", "START", "FESTIVAL_HOLDING"
    };

    private record Position(int x, int y, int radius) { }
    private static class Setting {
        String preset;
        String event;
        String trophy;
        Setting(String preset, String event, String trophy) {
            this.preset = preset;
            this.event = event;
            this.trophy = trophy;
        }
    }

    private final Map<Integer, Position> positions = new LinkedHashMap<>();
    private final Map<Integer, Setting> settings = new LinkedHashMap<>();
    private BufferedImage preview;
    private JComboBox<Integer> tileBox;
    private JComboBox<String> presetBox;
    private JCheckBox trophyBox;
    private JLabel status;
    private JPanel imagePanel;
    private boolean selecting;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try { new BoardTileEditor().open(); }
            catch (Exception error) {
                error.printStackTrace();
                JOptionPane.showMessageDialog(null, error.getMessage(), "Editor error", JOptionPane.ERROR_MESSAGE);
            }
        });
    }

    private void open() throws Exception {
        for (String line : Files.readAllLines(ROUTES).subList(1, Files.readAllLines(ROUTES).size())) {
            String[] f = parse(line);
            positions.put(Integer.parseInt(f[0]), new Position(Integer.parseInt(f[1]),
                    Integer.parseInt(f[2]), Integer.parseInt(f[3])));
        }
        List<String> config = Files.readAllLines(CONFIG);
        for (int i = 1; i < config.size(); i++) {
            String[] f = parse(config.get(i));
            settings.put(Integer.parseInt(f[0]), new Setting(f[1], f[2], f[3]));
        }
        refreshPreview();

        imagePanel = new JPanel() {
            @Override protected void paintComponent(Graphics graphics) {
                super.paintComponent(graphics);
                if (preview == null) return;
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                int side = Math.min(getWidth(), getHeight());
                int left = (getWidth() - side) / 2;
                int top = (getHeight() - side) / 2;
                g.drawImage(preview, left, top, side, side, null);
                g.setStroke(new BasicStroke(3));
                g.setColor(new Color(255, 196, 0));
                for (Map.Entry<Integer, Setting> entry : settings.entrySet()) {
                    if (!Boolean.parseBoolean(entry.getValue().trophy)) continue;
                    Position p = positions.get(entry.getKey());
                    int x = left + (int) Math.round(p.x() * side / 2048.0);
                    int y = top + (int) Math.round(p.y() * side / 2048.0);
                    int r = Math.max(12, (int) Math.round((p.radius() + 10) * side / 2048.0));
                    g.drawOval(x - r, y - r, r * 2, r * 2);
                }
                g.dispose();
            }
        };
        imagePanel.setPreferredSize(new Dimension(900, 900));
        imagePanel.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) { selectAt(event.getX(), event.getY()); }
        });

        tileBox = new JComboBox<>(settings.keySet().toArray(new Integer[0]));
        presetBox = new JComboBox<>(PRESETS);
        trophyBox = new JCheckBox("트로피 후보");
        status = new JLabel("칸을 클릭하고 프리셋을 선택하세요.");
        tileBox.addActionListener(e -> updateSelection());
        presetBox.addActionListener(e -> {
            if (!selecting) saveChanges();
        });
        trophyBox.addActionListener(e -> {
            if (!selecting) saveChanges();
        });
        JPanel controls = new JPanel(new GridLayout(6, 1, 8, 8));
        controls.setPreferredSize(new Dimension(240, 240));
        controls.add(new JLabel("칸 번호 (가운데 축제는 30/F)"));
        controls.add(tileBox);
        controls.add(new JLabel("색상 / 행동 프리셋"));
        controls.add(presetBox);
        controls.add(trophyBox);
        controls.add(status);
        JPanel right = new JPanel(new BorderLayout());
        right.add(controls, BorderLayout.NORTH);

        JFrame frame = new JFrame("보드 칸 프리셋 편집기");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.add(imagePanel, BorderLayout.CENTER);
        frame.add(right, BorderLayout.EAST);
        frame.pack();
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
        updateSelection();
    }

    private void selectAt(int clickX, int clickY) {
        int side = Math.min(imagePanel.getWidth(), imagePanel.getHeight());
        int left = (imagePanel.getWidth() - side) / 2;
        int top = (imagePanel.getHeight() - side) / 2;
        double x = (clickX - left) * 2048.0 / side;
        double y = (clickY - top) * 2048.0 / side;
        int closest = -1;
        double distance = Double.MAX_VALUE;
        for (Map.Entry<Integer, Position> entry : positions.entrySet()) {
            Position p = entry.getValue();
            double d = Math.hypot(x - p.x(), y - p.y());
            if (d < distance) { distance = d; closest = entry.getKey(); }
        }
        if (closest >= 0 && distance <= 65) tileBox.setSelectedItem(closest);
    }

    private void updateSelection() {
        if (tileBox == null || presetBox == null || trophyBox == null) return;
        Integer id = (Integer) tileBox.getSelectedItem();
        if (id == null) return;
        selecting = true;
        presetBox.setSelectedItem(settings.get(id).preset);
        trophyBox.setSelected(Boolean.parseBoolean(settings.get(id).trophy));
        trophyBox.setEnabled(settings.get(id).preset.equals("BLUE"));
        selecting = false;
        status.setText("선택: " + (id == 30 ? "F (30)" : id));
    }

    private void saveChanges() {
        Integer id = (Integer) tileBox.getSelectedItem();
        String preset = (String) presetBox.getSelectedItem();
        if (id == null || preset == null) return;
        Setting setting = settings.get(id);
        boolean candidate = preset.equals("BLUE") && trophyBox.isSelected();
        String trophy = Boolean.toString(candidate);
        if (setting.preset.equals(preset) && setting.event.equals(preset)
                && setting.trophy.equalsIgnoreCase(trophy)) return;
        setting.preset = preset;
        setting.event = preset;
        setting.trophy = trophy;
        selecting = true;
        trophyBox.setSelected(candidate);
        trophyBox.setEnabled(preset.equals("BLUE"));
        selecting = false;
        try {
            List<String> rows = new ArrayList<>();
            rows.add("id,colorPreset,event,trophyCandidate");
            for (Map.Entry<Integer, Setting> entry : settings.entrySet()) {
                Setting s = entry.getValue();
                rows.add(entry.getKey() + "," + s.preset + "," + s.event + "," + s.trophy);
            }
            Files.write(CONFIG, rows, StandardCharsets.UTF_8);
            refreshPreview();
            imagePanel.repaint();
            status.setText((id == 30 ? "F" : id) + " → " + preset
                    + (candidate ? " / 트로피 후보" : "") + " 저장됨");
        } catch (Exception error) {
            error.printStackTrace();
            JOptionPane.showMessageDialog(imagePanel, error.getMessage(), "Save failed", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void refreshPreview() throws Exception {
        preview = RenderBoardTiles.render(
            BOARD_DIR.resolve("board_arrows_clockwise.png"), ROUTES, CONFIG, false);
    }

    private static String[] parse(String line) {
        return line.replace("\"", "").split(",", -1);
    }
}
