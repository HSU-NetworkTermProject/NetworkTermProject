import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.awt.event.ActionEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Random;
import java.util.concurrent.ExecutionException;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;
import javax.swing.SwingConstants;
import javax.swing.Timer;

public class CampusRhythmGame extends MiniGameFrame {
    private static final String KEYS = "QWER";
    private static final int DURATION = 15_000;
    private static final int WINDOW = 250;
    private static final long MS = 1_000_000L;
    private static final int TRAVEL = 1200;
    static final int BEAT = 500;
    static final double[] MELODY = { 523.25, 659.25, 783.99, 659.25, 587.33, 698.46, 880, 698.46 };
    private static final Color[] COLORS = {
        new Color(93, 193, 255), new Color(136, 231, 178),
        new Color(255, 203, 104), new Color(231, 153, 249)
    };
    private static final String[] COUNTDOWN = { "READY", "3", "2", "1" };
    record Note(int lane, int time) {}
    private static final Note[] CHART = makeChart();

    enum Judgment {
        PERFECT, GOOD, BAD
    }

    private final RhythmPanel board = new RhythmPanel();
    private final int[][] counts = new int[4][Judgment.values().length];
    private final int[] players = { 1, 2, 3, 4 };
    private final Random random = new Random();
    private final boolean[] judged = new boolean[CHART.length];
    private final boolean[] held = new boolean[KEYS.length()];
    private final long[] flashUntil = new long[KEYS.length()];
    private long goTime;
    private boolean active, started;
    private final Judgment[] recent = new Judgment[4];
    private Clip audio;

    public CampusRhythmGame(MiniGames menu) {
        super(menu, "캠퍼스 리듬게임");
        remove(status);
        JPanel center = new JPanel(new BorderLayout());
        center.add(status, BorderLayout.NORTH);
        center.add(board, BorderLayout.CENTER);
        add(center, BorderLayout.CENTER);
        setSize(820, 570);
        setLocationRelativeTo(menu);
        bindKeys();
        addWindowFocusListener(new WindowAdapter() {
            @Override
            public void windowLostFocus(WindowEvent event) {
                Arrays.fill(held, false);
            }
        });
        restart();
        setVisible(true);
        prepareAudio();
    }

    static Note[] makeChart() {
        int[] offsets = { 0, BEAT, 2 * BEAT, 3 * BEAT };
        int[] rotations = { 0, 0, 2, 2, 1, 1, 3 };
        Note[] notes = new Note[rotations.length * offsets.length];
        for (int phrase = 0; phrase < rotations.length; phrase++) {
            for (int slot = 0; slot < offsets.length; slot++) {
                int lane = (slot + rotations[phrase]) % KEYS.length();
                notes[phrase * offsets.length + slot] =
                        new Note(lane, 2 * BEAT + phrase * 4 * BEAT + offsets[slot]);
            }
        }
        return notes;
    }

    static Judgment judge(long deltaNanos) {
        if (deltaNanos < -WINDOW * MS || deltaNanos > WINDOW * MS) return Judgment.BAD;
        long distance = Math.abs(deltaNanos);
        if (distance <= 80 * MS) return Judgment.PERFECT;
        return Judgment.GOOD;
    }

    static void shufflePlayers(int[] players, Random random) {
        for (int i = players.length - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            int player = players[i];
            players[i] = players[j];
            players[j] = player;
        }
    }

    static long rankingScore(int[] counts, int notesPerLane) {
        return counts[Judgment.PERFECT.ordinal()] * (notesPerLane + 1L)
                + counts[Judgment.GOOD.ordinal()];
    }

    private void bindKeys() {
        for (int lane = 0; lane < KEYS.length(); lane++) {
            final int index = lane;
            for (boolean release : new boolean[] { false, true }) {
                String action = (release ? "released " : "pressed ") + KEYS.charAt(lane);
                getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                        .put(KeyStroke.getKeyStroke(action), action);
                getRootPane().getActionMap().put(action, new AbstractAction() {
                    @Override
                    public void actionPerformed(ActionEvent event) {
                        if (release) held[index] = false;
                        else if (!held[index]) {
                            held[index] = true;
                            hit(index);
                        }
                    }
                });
            }
        }
    }

    private void restart() {
        shufflePlayers(players, random);
        for (int[] row : counts) Arrays.fill(row, 0);
        Arrays.fill(judged, false);
        Arrays.fill(flashUntil, 0);
        Arrays.fill(recent, null);
        board.results.setVisible(false);
        board.results.removeAll();
        title.setText("캠퍼스 리듬게임 · 4인 동시 대결");
        status.setText("아래에 표시된 자기 키를 맡으세요. 노트가 판정선에 닿을 때 누르세요.");
        choices.removeAll();
        choices.setLayout(new GridLayout(1, 2, 8, 8));
        addButton("시작", this::begin);
        addButton("미니게임 선택", this::backToMenu);
        refresh();
        board.repaint();
    }

    private void begin() {
        active = true;
        started = false;
        goTime = System.nanoTime() + 4000 * MS;
        status.setText("READY");
        choices.removeAll();
        choices.setLayout(new GridLayout(1, 1));
        addButton("미니게임 선택", this::backToMenu);
        refresh();
        timer = new Timer(16, event -> tick());
        timer.start();
    }

    private void tick() {
        if (!active) return;
        long elapsed = System.nanoTime() - goTime;
        if (elapsed < 0) {
            status.setText(COUNTDOWN[(int) ((elapsed + 4000 * MS) / (1000 * MS))]);
        } else {
            if (!started) {
                started = true;
                if (audio != null) {
                    audio.setMicrosecondPosition(elapsed / 1000);
                    audio.start();
                }
            }
            expireNotes(elapsed);
            if (elapsed >= DURATION * MS) {
                showResult();
                return;
            }
            updateHud(elapsed);
        }
        board.repaint();
    }

    private void hit(int lane) {
        if (!active) return;
        long elapsed = System.nanoTime() - goTime;
        if (elapsed < 0 || elapsed >= DURATION * MS) return;
        flashUntil[lane] = elapsed + 120 * MS;
        expireNotes(elapsed);
        int best = -1;
        long distance = WINDOW * MS + 1;
        for (int i = 0; i < CHART.length; i++) {
            Note note = CHART[i];
            long difference = Math.abs(elapsed - note.time() * MS);
            if (!judged[i] && note.lane() == lane && difference < distance) {
                best = i;
                distance = difference;
            }
        }
        if (best >= 0) record(best, judge(distance));
        updateHud(elapsed);
        board.repaint();
    }

    private void expireNotes(long elapsed) {
        for (int i = 0; i < CHART.length; i++) {
            if (!judged[i] && elapsed > (CHART[i].time() + WINDOW) * MS) {
                record(i, Judgment.BAD);
            }
        }
    }

    private void record(int index, Judgment judgment) {
        judged[index] = true;
        int lane = CHART[index].lane();
        recent[lane] = judgment;
        counts[lane][judgment.ordinal()]++;
    }

    private void updateHud(long elapsed) {
        status.setText(String.format("%s남은 시간 %.1f초", elapsed < 500 * MS ? "GO · " : "",
                (DURATION - elapsed / (double) MS) / 1000));
    }

    private void showResult() {
        stopRound();
        title.setText("캠퍼스 리듬게임 · 순위 발표");
        status.setText("PERFECT 우선 · 동률이면 GOOD 우선 · 둘 다 같으면 공동 순위");
        long[] scores = new long[players.length];
        Integer[] order = { 0, 1, 2, 3 };
        for (int lane : order) scores[lane] = rankingScore(counts[lane], CHART.length / players.length);
        Arrays.sort(order, Comparator.comparingLong((Integer lane) -> scores[lane]).reversed());
        board.results.removeAll();
        for (int lane : order) {
            int rank = rank(scores, lane, true);
            JLabel row = new JLabel(String.format(
                    "%d위   참가자 %d (%c)     PERFECT %d     GOOD %d     BAD %d",
                    rank, players[lane], KEYS.charAt(lane), counts[lane][0], counts[lane][1],
                    counts[lane][2]), SwingConstants.CENTER);
            row.setOpaque(true);
            row.setBackground(rank == 1 ? COLORS[lane] : new Color(231, 235, 242));
            row.setFont(row.getFont().deriveFont(java.awt.Font.BOLD, rank == 1 ? 21f : 17f));
            board.results.add(row);
        }
        board.results.setVisible(true);
        board.revalidate();
        choices.removeAll();
        choices.setLayout(new GridLayout(1, 2, 8, 8));
        addButton("다시 하기", this::restart);
        addButton("미니게임 선택", this::backToMenu);
        refresh();
        board.repaint();
    }

    private void stopRound() {
        active = started = false;
        if (timer != null) {
            timer.stop();
            timer = null;
        }
        if (audio != null) audio.stop();
    }

    @Override
    public void dispose() {
        stopRound();
        if (audio != null) {
            audio.close();
            audio = null;
        }
        super.dispose();
    }

    private void prepareAudio() {
        new SwingWorker<Clip, Void>() {
            @Override
            protected Clip doInBackground() {
                Clip custom = loadCustomAudio();
                if (custom != null) return custom;
                int rate = 16_000;
                byte[] pcm = new byte[rate * DURATION / 1000];
                int beatSamples = rate * BEAT / 1000;
                for (int i = 0; i < pcm.length; i++) {
                    double time = (i % beatSamples) / (double) rate;
                    int beat = i / beatSamples;
                    double pitch = MELODY[beat % MELODY.length];
                    double volume = beat % 2 == 0 ? 55 : 24;
                    pcm[i] = (byte) (volume * Math.min(1, time * 500) * Math.exp(-25 * time)
                            * Math.sin(2 * Math.PI * pitch * time));
                }
                Clip clip = null;
                try {
                    clip = AudioSystem.getClip();
                    clip.open(new AudioFormat(rate, 8, 1, true, false), pcm, 0, pcm.length);
                    return clip;
                } catch (Exception unavailable) {
                    if (clip != null) clip.close();
                    return null;
                }
            }

            @Override
            protected void done() {
                try {
                    Clip clip = get();
                    if (clip == null) return;
                    if (!isDisplayable()) {
                        clip.close();
                        return;
                    }
                    audio = clip;
                    if (active && started) {
                        audio.setMicrosecondPosition((System.nanoTime() - goTime) / 1000);
                        audio.start();
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException unavailable) {
                    // 오디오 없이도 같은 채보를 플레이할 수 있다.
                }
            }
        }.execute();
    }

    private static Clip loadCustomAudio() {
        File file = new File("campus-rhythm.wav");
        if (!file.isFile()) return null;
        Clip clip = null;
        try (AudioInputStream stream = AudioSystem.getAudioInputStream(file)) {
            clip = AudioSystem.getClip();
            clip.open(stream);
            return clip;
        } catch (Exception unavailable) {
            if (clip != null) clip.close();
            return null;
        }
    }

    private final class RhythmPanel extends JPanel {
        private final JPanel results = new JPanel(new GridLayout(4, 1, 0, 8));

        RhythmPanel() {
            super(new BorderLayout());
            add(results, BorderLayout.CENTER);
            results.setVisible(false);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (results.isVisible()) return;
            int width = getWidth();
            int line = Math.max(0, getHeight() - 68);
            long elapsed = active ? System.nanoTime() - goTime : Long.MIN_VALUE;
            for (int lane = 0; lane < KEYS.length(); lane++) {
                int left = lane * width / KEYS.length();
                int right = (lane + 1) * width / KEYS.length();
                boolean flash = elapsed >= 0 && elapsed < flashUntil[lane];
                graphics.setColor(flash ? COLORS[lane].darker() : new Color(28, 34, 49));
                graphics.fillRect(left, 0, right - left - 1, getHeight());
                graphics.setColor(COLORS[lane]);
                graphics.drawLine(left, line, right - 2, line);
                String label = "참가자 " + players[lane] + " · " + KEYS.charAt(lane);
                drawCentered(graphics, label, (left + right) / 2, line + 23);
                if (recent[lane] != null) {
                    drawCentered(graphics, recent[lane].name() + " · PERFECT " + counts[lane][0],
                            (left + right) / 2, line + 46);
                }
            }
            if (!active || elapsed < 0) return;
            for (int i = 0; i < CHART.length; i++) {
                Note note = CHART[i];
                double until = note.time() - elapsed / (double) MS;
                if (judged[i] || until > TRAVEL || until < -WINDOW) continue;
                int y = line - (int) (until * line / TRAVEL);
                int left = note.lane() * width / KEYS.length();
                int right = (note.lane() + 1) * width / KEYS.length();
                graphics.setColor(COLORS[note.lane()]);
                graphics.fillRoundRect(left + 10, y - 7, Math.max(0, right - left - 20), 14, 8, 8);
            }
        }

        private void drawCentered(Graphics graphics, String text, int center, int y) {
            graphics.drawString(text, center - graphics.getFontMetrics().stringWidth(text) / 2, y);
        }
    }
}
