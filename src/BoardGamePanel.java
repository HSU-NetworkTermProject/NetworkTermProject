import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.Cursor;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.function.IntConsumer;
import javax.swing.JPanel;
import javax.swing.Timer;

/** Board view for the copied client. The server remains authoritative for positions. */
public class BoardGamePanel extends JPanel {
    private static final Color[] PLAYER_COLORS = {
        new Color(231, 76, 60), new Color(0, 150, 190),
        new Color(244, 143, 39), new Color(156, 75, 191)
    };
    private final Map<Integer, int[]> positions = new HashMap<>();
    private final Map<Integer, int[]> routeTargets = new HashMap<>();
    private final Map<Integer, Integer> players = new HashMap<>();
    private final Map<Integer, Integer> displayedTiles = new HashMap<>();
    private final Map<Integer, Integer> characters = new HashMap<>();
    private final Map<Integer, Long> rewards = new HashMap<>();
    private final Set<Integer> deferredRewards = new HashSet<>();
    private final ArrayDeque<Step> steps = new ArrayDeque<>();
    private final Timer motionTimer = new Timer(16, event -> {
        advanceMotion(System.nanoTime());
        repaint();
    });
    private static final long STEP_NS = 230_000_000L;
    private static final long CAMERA_NS = 520_000_000L;
    private static final long REWARD_NS = 650_000_000L;
    private record Step(int player, int from, int to) {}
    private record Camera(int x, int y, int size) {}
    private record Foot(int player, double x, double y, double hop, double squash, double reward) {}
    private long stepStart;
    private boolean covered;
    private final Map<Integer, Boolean> festivalRules = new HashMap<>();
    private final Set<Integer> festivalWaiting = new HashSet<>();
    private BufferedImage board;
    private Integer trophyTile;
    private Integer focusedPlayerId;
    private boolean overview;
    private int localPlayerId;

    public void setOverview(boolean visible, int playerId) {
        overview = visible;
        localPlayerId = playerId;
        repaint();
    }
    private Camera previousCamera = new Camera(0, 0, 2048);
    private long cameraStart;
    private int rollingPlayer;
    private int remainingSteps = -1;
    private boolean countRouteSteps;
    private int[] choiceTargets = new int[0];
    private int dieFace;
    private int dieMultiplier = 1;
    public void setDieMultiplier(int multiplier) { dieMultiplier = multiplier; repaint(); }
    private double dieProgress = 1;
    private Integer dieTile;
    private boolean rollAvailable;
    private Runnable rollAction;
    private IntConsumer choiceAction;

    public BoardGamePanel() {
        setPreferredSize(new Dimension(680, 680));
        addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) {
                if (choiceTargets.length > 0) {
                    int size = choiceArrowSize();
                    int selected = -1;
                    double nearest = Double.POSITIVE_INFINITY;
                    for (int target : choiceTargets) {
                        int[] point = tileOnScreen(target);
                        if (point == null) continue;
                        int dx = event.getX() - point[0], dy = event.getY() - point[1];
                        if (Math.abs(dx) <= size && dy >= -2 * size - 5 && dy <= 12) {
                            double distance = Math.hypot(dx, dy + size);
                            if (distance < nearest) {
                                nearest = distance;
                                selected = target;
                            }
                        }
                    }
                    if (selected >= 0) {
                        clearChoices();
                        if (choiceAction != null) choiceAction.accept(selected);
                    }
                    return;
                }
                if (rollAvailable && rollAction != null) {
                    setRollAvailable(false);
                    rollAction.run();
                }
            }
        });
        try {
            List<String> rows = Files.readAllLines(Path.of("assets/board/board_tiles_measured.csv"));
            for (int i = 1; i < rows.size(); i++) {
                String[] f = rows.get(i).replace("\"", "").split(",", -1);
                positions.put(Integer.parseInt(f[0]),
                        new int[] {Integer.parseInt(f[1]), Integer.parseInt(f[2])});
                routeTargets.put(Integer.parseInt(f[0]), f[5].isEmpty() ? new int[0]
                    : java.util.Arrays.stream(f[5].split("\\|")).mapToInt(Integer::parseInt).toArray());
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
        if (!positions.containsKey(tileId)) return;
        Integer previous = players.put(playerId, tileId);
        if (previous == null || covered || !isShowing()) {
            displayedTiles.put(playerId, tileId);
        } else if (previous != tileId) {
            if (steps.isEmpty()) stepStart = System.nanoTime();
            steps.addLast(new Step(playerId, previous, tileId));
            if (playerId == rollingPlayer && remainingSteps >= 0) {
                dieFace = 0;
                dieTile = null;
            }
        }
        updateMotionTimer();
        repaint();
    }

    public void setCharacter(int playerId, int character) {
        characters.put(playerId, character);
        repaint();
    }

    public boolean isMoving() {
        return !steps.isEmpty();
    }

    public void celebrate(int playerId) {
        if (!players.containsKey(playerId)) return;
        if (covered) deferredRewards.add(playerId);
        else {
            long now = System.nanoTime();
            long landing = now;
            int index = 0;
            for (Step step : steps) {
                index++;
                if (step.player() == playerId) landing = Math.max(landing, stepStart + index * STEP_NS);
            }
            rewards.put(playerId, landing);
        }
        repaint();
    }

    public void setCovered(boolean covered) {
        this.covered = covered;
        if (covered) settleMotion();
        else {
            long now = System.nanoTime();
            for (int id : deferredRewards) rewards.put(id, now);
            deferredRewards.clear();
        }
        updateMotionTimer();
    }

    private void settleMotion() {
        steps.clear();
        remainingSteps = -1;
        rewards.clear();
        deferredRewards.clear();
        displayedTiles.clear();
        displayedTiles.putAll(players);
    }

    private void advanceMotion(long now) {
        while (!steps.isEmpty() && now - stepStart >= STEP_NS) {
            Step step = steps.removeFirst();
            displayedTiles.put(step.player(), step.to());
            if (countRouteSteps && step.player() == rollingPlayer && remainingSteps > 0
                && isRouteStep(step)) remainingSteps--;
            stepStart += STEP_NS;
        }
        rewards.values().removeIf(start -> now - start >= REWARD_NS);
    }

    private void updateMotionTimer() {
        if (isShowing() && !covered && !players.isEmpty()) motionTimer.start();
        else motionTimer.stop();
    }

    @Override public void removeNotify() {
        motionTimer.stop();
        settleMotion();
        super.removeNotify();
    }

    public void removePlayer(int playerId) {
        players.remove(playerId);
        displayedTiles.remove(playerId);
        characters.remove(playerId);
        rewards.remove(playerId);
        deferredRewards.remove(playerId);
        if (steps.removeIf(step -> step.player() == playerId)) {
            settleMotion();
        }
        updateMotionTimer();
        if (focusedPlayerId != null && focusedPlayerId == playerId) focusedPlayerId = null;
        repaint();
    }

    public void focusPlayer(int playerId) {
        long now = System.nanoTime();
        previousCamera = camera(now);
        cameraStart = now;
        focusedPlayerId = playerId;
        repaint();
    }

    public void clearFocus() {
        focusedPlayerId = null;
        repaint();
    }

    public void clearGame() {
        players.clear();
        characters.clear();
        settleMotion();
        covered = false;
        updateMotionTimer();
        festivalRules.clear();
        festivalWaiting.clear();
        trophyTile = null;
        focusedPlayerId = null;
        choiceTargets = new int[0];
        dieFace = 0;
        dieTile = null;
        setRollAvailable(false);
        repaint();
    }

    public void setTrophyTile(Integer tileId) {
        trophyTile = tileId;
        repaint();
    }

    public void showChoices(int[] targets) {
        choiceTargets = targets.clone();
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        repaint();
    }

    public void clearChoices() {
        choiceTargets = new int[0];
        setRollAvailable(rollAvailable);
        repaint();
    }

    public void showDie(int face) {
        dieFace = face;
        dieProgress = 1;
        repaint();
    }

    public void revealRoll(int playerId, int face) {
        rollingPlayer = playerId;
        remainingSteps = face;
        countRouteSteps = !festivalRules.containsKey(playerId);
        showDie(face);
    }

    public void rollDie(int result, double progress) {
        if (dieFace == 0 && focusedPlayerId != null) dieTile = players.get(focusedPlayerId);
        dieFace = result;
        dieProgress = progress;
        repaint();
    }

    public void hideDie() {
        dieMultiplier = 1;
        remainingSteps = -1;
        dieFace = 0;
        dieTile = null;
        repaint();
    }

    public void setRollAvailable(boolean available) {
        rollAvailable = available;
        setCursor(Cursor.getPredefinedCursor(available || choiceTargets.length > 0
            ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
        repaint();
    }

    public void setRollAction(Runnable action) { rollAction = action; }

    public void setChoiceAction(IntConsumer action) { choiceAction = action; }

    public void showFestivalRule(int playerId, boolean odd) {
        festivalRules.put(playerId, odd);
        festivalWaiting.remove(playerId);
        repaint();
    }

    public void festivalFailed(int playerId) {
        festivalWaiting.add(playerId);
        repaint();
    }

    public void clearFestivalRule(int playerId) {
        festivalRules.remove(playerId);
        festivalWaiting.remove(playerId);
        repaint();
    }

    private record View(int left, int top, int width, int height, int sourceX, int sourceY,
                        int sourceWidth, int sourceHeight, double scale) {}

    private View boardView() {
        int width = Math.max(1, getWidth()), height = Math.max(1, getHeight());
        int side = Math.min(width, height);
        if (overview) {
            return new View((width - side) / 2, (height - side) / 2, side, side,
                0, 0, 2048, 2048, side / 2048.0);
        }
        Camera camera = camera(System.nanoTime());
        return new View((width - side) / 2, (height - side) / 2, side, side,
            camera.x(), camera.y(), camera.size(), camera.size(), side / (double) camera.size());
    }

    private int[] tileOnScreen(int tileId) {
        int[] point = positions.get(tileId);
        if (point == null) return null;
        View view = boardView();
        return new int[] {
            view.left + (int) Math.round((point[0] - view.sourceX) * view.scale),
            view.top + (int) Math.round((point[1] - view.sourceY) * view.scale)
        };
    }

    private Camera camera(long now) {
        if (focusedPlayerId == null || !players.containsKey(focusedPlayerId)) return new Camera(0, 0, 2048);
        Step moving = steps.peekFirst();
        int followedPlayer = moving == null ? focusedPlayerId : moving.player();
        double[] xy = worldFoot(followedPlayer, now);
        int size = 1205;
        int x = clamp((int) Math.round(xy[0]) - size / 2, 0, 2048 - size);
        int y = clamp((int) Math.round(xy[1]) - size / 2, 0, 2048 - size);
        double t = Math.min(1, (now - cameraStart) / (double) CAMERA_NS);
        double eased = t * t * (3 - 2 * t);
        return new Camera(interpolate(previousCamera.x(), x, eased),
            interpolate(previousCamera.y(), y, eased), interpolate(previousCamera.size(), size, eased));
    }

    private static int interpolate(int from, int to, double progress) {
        return (int) Math.round(from + (to - from) * progress);
    }

    private boolean isRouteStep(Step step) {
        return java.util.Arrays.stream(routeTargets.getOrDefault(step.from(), new int[0]))
            .anyMatch(to -> to == step.to());
    }

    private double progress(long now) {
        return Math.min(1, Math.max(0, (now - stepStart) / (double) STEP_NS));
    }

    private double[] worldFoot(int player, long now) {
        int tile = displayedTiles.getOrDefault(player, players.get(player));
        int[] a = positions.get(tile);
        Step step = steps.peekFirst();
        if (step == null || step.player() != player) return new double[] {a[0], a[1]};
        a = positions.get(step.from());
        int[] b = positions.get(step.to());
        double t = Math.min(1, progress(now) / .80);
        // Festival transfers and card teleports arrive as a single server MOVE without a route edge.
        if (!isRouteStep(step)) {
            int[] point = t < .5 ? a : b;
            return new double[] {point[0], point[1]};
        }
        double eased = t * t * (3 - 2 * t);
        return new double[] {a[0] + (b[0] - a[0]) * eased, a[1] + (b[1] - a[1]) * eased};
    }

    @Override protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int side = Math.min(getWidth(), getHeight());
        View view = boardView();
        int left = view.left, top = view.top;
        if (board == null) {
            g.setColor(Color.DARK_GRAY);
            g.drawString("보드 이미지를 읽지 못했습니다.", 20, 30);
            g.dispose();
            return;
        }
        int sourceX = view.sourceX, sourceY = view.sourceY;
        g.drawImage(board, left, top, left + view.width, top + view.height,
            sourceX, sourceY, sourceX + view.sourceWidth, sourceY + view.sourceHeight, null);
        double scale = view.scale;

        if (rollAvailable) {
            g.setColor(new Color(25, 35, 55, 215));
            g.fillRoundRect(left + 12, top + 12, 280, 34, 14, 14);
            g.setColor(Color.WHITE);
            g.setFont(new Font("SansSerif", Font.BOLD, 15));
            Boolean odd = festivalRules.get(focusedPlayerId);
            g.drawString(odd == null ? "보드를 클릭해 주사위 굴리기"
                : "축제 탈출: " + (odd ? "홀수" : "짝수") + "를 굴리세요", left + 24, top + 35);
        } else if (focusedPlayerId != null && festivalWaiting.contains(focusedPlayerId)) {
            g.setColor(new Color(25, 35, 55, 215));
            g.fillRoundRect(left + 12, top + 12, 280, 34, 14, 14);
            g.setColor(Color.WHITE);
            g.setFont(new Font("SansSerif", Font.BOLD, 15));
            g.drawString("축제 탈출 실패 · 다음 턴 자동 복귀", left + 24, top + 35);
        }

        for (int i = 0; i < choiceTargets.length; i++) {
            int[] p = positions.get(choiceTargets[i]);
            if (p == null) continue;
            int x = left + (int) Math.round((p[0] - sourceX) * scale);
            int y = top + (int) Math.round((p[1] - sourceY) * scale);
            int size = choiceArrowSize();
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

        Graphics2D pieces = (Graphics2D) g.create();
        pieces.clipRect(left, top, view.width, view.height);
        drawMascots(pieces, left, top, sourceX, sourceY, scale);
        pieces.dispose();
        if (trophyTile != null && positions.containsKey(trophyTile)) {
            int[] p = positions.get(trophyTile);
            int x = left + (int) Math.round((p[0] + 15 - sourceX) * scale);
            int y = top + (int) Math.round((p[1] - 15 - sourceY) * scale);
            int size = Math.max(18, (int) Math.round(48 * scale));
            drawTrophy(g, x, y, size);
            if (overview) mapLabel(g, x, y - size / 2 - 9, "트로피");
        }
        if (dieFace >= 1 && dieFace <= 6 && dieTile != null) {
            int[] point = tileOnScreen(dieTile);
            int size = Math.max(27, side / 16);
            size += (int) Math.round(size * 0.4 * (1 - dieProgress));
            if (point != null) Dice3DRenderer.draw(g, point[0], point[1],
                size, dieFace, dieProgress);
            if (point != null && dieMultiplier == 2) {
                g.setFont(new Font("SansSerif", Font.BOLD, 24));
                g.setColor(Color.WHITE);
                g.drawString("X 2 !!", point[0] + size, point[1]);
                g.setColor(new Color(220, 55, 65));
                g.drawString("X 2 !!", point[0] + size + 1, point[1] + 1);
            }
        }
        if (remainingSteps >= 0) {
            String caption = countRouteSteps && dieFace == 0
                ? "남은 이동 " + remainingSteps + "칸" : "주사위 " + remainingSteps;
            g.setFont(Theme.TITLE);
            int width = g.getFontMetrics().stringWidth(caption) + 32;
            int x = left + (side - width) / 2;
            g.setColor(Theme.INK);
            g.fillRoundRect(x, top + 12, width, 44, 18, 18);
            g.setColor(Color.WHITE);
            g.drawString(caption, x + 16, top + 43);
        }
        g.dispose();
    }

    private void drawMascots(Graphics2D g, int left, int top, int sourceX, int sourceY, double scale) {
        long now = System.nanoTime();
        double size = Math.max(24, Math.min(58, 104 * scale));
        List<Integer> ids = players.keySet().stream().sorted().toList();
        List<Foot> feet = new ArrayList<>();
        Step moving = steps.peekFirst();
        for (int id : ids) {
            double[] point = worldFoot(id, now);
            int tile = displayedTiles.getOrDefault(id, players.get(id));
            List<Integer> group = ids.stream()
                .filter(other -> displayedTiles.getOrDefault(other, players.get(other)) == tile).toList();
            int slot = group.indexOf(id);
            boolean centeredFront = group.size() == 3 && slot == 2;
            double dx = group.size() == 1 || centeredFront ? 0 : (slot % 2 == 0 ? -1 : 1) * size * .31;
            double dy = group.size() <= 2 ? 0 : (slot < 2 ? -1 : 1) * size * .19;
            double idle = covered ? 0 : .8 + .8 * Math.sin(now / 340_000_000.0 + id);
            double hop = idle;
            double squash = 0;
            if (moving != null && moving.player() == id) {
                double t = progress(now);
                hop = size * .32 * Math.sin(Math.PI * Math.min(1, t / .8));
                if (t > .8) squash = .10 * Math.sin(Math.PI * (t - .8) / .2);
                dx *= 1 - Math.sin(Math.PI * Math.min(1, t / .8));
            }
            double reward = rewards.containsKey(id) ? (now - rewards.get(id)) / (double) REWARD_NS : 0;
            if (reward > 0 && reward < 1) hop += size * .36 * Math.sin(Math.PI * reward);
            feet.add(new Foot(id, left + (point[0] - sourceX) * scale + dx,
                top + (point[1] - sourceY) * scale + dy, hop, squash, reward));
        }
        feet.sort(Comparator.comparingDouble(Foot::y).thenComparingInt(Foot::player));
        for (Foot foot : feet) drawGround(g, foot, size);
        for (Foot foot : feet) drawMascot(g, foot, size);
        if (overview) for (Foot foot : feet) {
            if (foot.player() == localPlayerId)
                mapLabel(g, (int) foot.x(), (int) foot.y() + 16, "나");
        }
    }

    private int choiceArrowSize() {
        return Math.max(18, Math.min(getWidth(), getHeight()) / 28);
    }

    private void mapLabel(Graphics2D g, int x, int baseline, String text) {
        g.setFont(new Font("SansSerif", Font.BOLD, 13));
        int width = g.getFontMetrics().stringWidth(text);
        g.setColor(new Color(25, 35, 55));
        g.fillRoundRect(x - width / 2 - 5, baseline - 14, width + 10, 19, 8, 8);
        g.setColor(Color.WHITE);
        g.drawString(text, x - width / 2, baseline);
    }

    private void drawGround(Graphics2D g, Foot foot, double size) {
        int x = (int) Math.round(foot.x()), y = (int) Math.round(foot.y());
        double lift = Math.min(1, foot.hop() / (size * .4));
        int width = (int) (size * (.46 - .18 * lift));
        int height = Math.max(4, width / 3);
        g.setColor(new Color(20, 26, 40, (int) (105 - 67 * lift)));
        g.fillOval(x - width / 2, y - height / 2, width, height);
        if (Integer.valueOf(foot.player()).equals(focusedPlayerId)) {
            int ring = (int) (size * .68);
            g.setColor(PLAYER_COLORS[(foot.player() - 1) % PLAYER_COLORS.length]);
            g.setStroke(new BasicStroke(2.4f));
            g.drawOval(x - ring / 2, y - ring / 6, ring, ring / 3);
        }
    }

    private void drawMascot(Graphics2D g, Foot foot, double size) {
        int id = foot.player();
        int x = (int) Math.round(foot.x());
        int y = (int) Math.round(foot.y() - foot.hop());
        Color color = PLAYER_COLORS[(id - 1) % PLAYER_COLORS.length];
        if (!Mascots.draw(g, characters.getOrDefault(id, 0), x, y, size, size * .93, foot.squash())) {
            g.setColor(color);
            g.fillOval(x - 9, y - 18, 18, 18);
            g.setColor(Color.WHITE);
            g.drawString(Integer.toString(id), x - 4, y - 4);
        }
        if (Integer.valueOf(id).equals(focusedPlayerId)) {
            int arrowY = y - (int) size - 5;
            Polygon arrow = new Polygon(new int[] {x - 6, x + 6, x}, new int[] {arrowY - 8, arrowY - 8, arrowY}, 3);
            g.setColor(color);
            g.fillPolygon(arrow);
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(1.3f));
            g.drawPolygon(arrow);
        }
        if (foot.reward() > 0 && foot.reward() < 1) {
            int radius = Math.max(3, (int) (size * (.1 + .18 * foot.reward())));
            star(g, x - (int) (size * .35), y - (int) (size * .65), radius);
            star(g, x + (int) (size * .38), y - (int) (size * .38), radius / 2 + 2);
        }
    }

    private static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }

    private static void drawTrophy(Graphics2D graphics, int x, int y, int size) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.translate(x - size / 2.0, y - size / 2.0);
        g.scale(size / 32.0, size / 32.0);
        Color outline = new Color(79, 43, 17);
        Color gold = new Color(255, 191, 35);
        for (int width : new int[] {5, 2}) {
            g.setColor(width == 5 ? outline : gold);
            g.setStroke(new BasicStroke(width));
            g.drawRoundRect(3, 6, 26, 10, 9, 9);
            g.drawLine(16, 19, 16, 25);
        }
        Path2D cup = new Path2D.Double();
        cup.moveTo(7, 3);
        cup.lineTo(25, 3);
        cup.curveTo(25, 27, 7, 27, 7, 3);
        cup.closePath();
        g.setPaint(new GradientPaint(10, 6, new Color(255, 243, 130), 22, 12, new Color(245, 150, 8)));
        g.fill(cup);
        g.setColor(outline);
        g.draw(cup);
        g.fillRoundRect(7, 24, 18, 7, 3, 3);
        g.setColor(gold);
        g.fillRect(11, 26, 10, 3);
        g.setColor(Color.WHITE);
        g.drawLine(11, 7, 12, 11);
        g.dispose();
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
