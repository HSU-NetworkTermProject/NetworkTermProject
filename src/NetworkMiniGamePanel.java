import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.awt.Font;
import java.awt.Dimension;
import java.awt.event.ActionEvent;
import java.util.Random;
import java.util.Map;
import java.util.HashMap;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import javax.swing.AbstractAction;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.Timer;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;

/** One local attempt per client; the server gathers all four results. */
public class NetworkMiniGamePanel extends JPanel {
    private final JLabel title = new JLabel("", SwingConstants.CENTER);
    private final JLabel status = new JLabel("", SwingConstants.CENTER);
    private final JPanel buttons = new JPanel();
    private final Consumer<String> send;
    private final Runnable onReturn;
    private final IntFunction<String> playerName;
    private final int myId;
    private final int gameId;
    private Timer timer;
    private long goTime;
    private int clicks;
    private long bookDeadline;
    private boolean submitted;
    private final Random random = new Random();
    private int[] keyAnswers;
    private final boolean[] roomsOpened = new boolean[3];
    private final boolean[] keysUsed = new boolean[6];
    private final boolean[][] failedKeys = new boolean[3][6];
    private int selectedRoom = -1;
    private int selectedKey = -1;
    private int keyAttempts;
    private long rhythmStart;
    private static final CampusRhythmGame.Note[] RHYTHM_CHART = CampusRhythmGame.makeChart();
    private final boolean[] notesJudged = new boolean[RHYTHM_CHART.length];
    private int rhythmPerfect;
    private int rhythmGood;
    private int rhythmBad;
    private int rhythmMiss;
    private boolean rhythmKeyDown;
    private long lastRhythmInput = -1000;
    private String rhythmFeedback = "";
    private long rhythmFeedbackAt;
    private RhythmBoard rhythmBoard;
    private Clip rhythmAudio;
    private boolean audioStarted;
    private final Map<Integer, Integer> bookCounts = new HashMap<>();
    private int rpsFirst;
    private int rpsSecond;
    private JLabel rpsLeft;
    private JLabel rpsRight;
    private final JLabel scoreboard = new JLabel("", SwingConstants.CENTER);
    private final JLabel illustration = new JLabel("", SwingConstants.CENTER);
    private final JPanel artCenter = new JPanel(new BorderLayout(0, 2));
    private Timer artTimer;
    private long lastPageFlip;
    private static final Color ACTION = new Color(46, 69, 108);

    public NetworkMiniGamePanel(int round, int gameId, int myId,
            Consumer<String> send, IntFunction<String> playerName, Runnable onReturn) {
        this.gameId = gameId;
        this.myId = myId;
        this.send = send;
        this.playerName = playerName;
        this.onReturn = onReturn;
        setOpaque(gameId != 1 && gameId != 3 && gameId != 4);
        setBackground(Theme.CREAM);
        setBorder(Theme.padding(12, 14, 12, 14));
        title.setFont(Theme.TITLE);
        title.setForeground(Theme.INK);
        status.setFont(Theme.BOLD);
        status.setForeground(Theme.INK);
        buttons.setOpaque(false);
        setPreferredSize(new Dimension(560, gameId == 5 ? 500 : gameId == 4 ? 400 : 340));
        setLayout(new BorderLayout(8, 8));
        title.setText("라운드 " + round + " 미니게임");
        add(title, BorderLayout.NORTH);
        add(status, BorderLayout.CENTER);
        add(buttons, BorderLayout.SOUTH);
        add(scoreboard, BorderLayout.WEST);
        if (gameId == 1) reaction();
        else if (gameId == 2) rockPaperScissors();
        else if (gameId == 3) bookFlip();
        else if (gameId == 4) classroomKeys();
        else rhythm();
    }

    @Override protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        if (!isOpaque()) {
            java.awt.Graphics2D card = (java.awt.Graphics2D) graphics.create();
            card.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            card.setColor(getBackground());
            card.fillRoundRect(0, 0, getWidth(), getHeight(), 36, 36);
            card.dispose();
        }
    }

    private void button(String label, Runnable action) {
        JButton button = gameId == 1 || gameId == 3 || gameId == 4
            ? primaryButton(label) : new JButton(label);
        button.addActionListener(event -> action.run());
        buttons.add(button);
        buttons.revalidate();
        buttons.repaint();
    }

    private void clearButtons() {
        buttons.removeAll();
        buttons.revalidate();
        buttons.repaint();
    }

    private void reaction() {
        title.setText("수강 신청 순발력");
        showIllustration("enroll/wait", 182, BorderLayout.NORTH);
        status.setText("네 명이 준비하면 같은 GO 신호가 표시됩니다.");
        readyButton();
    }

    private void rockPaperScissors() {
        title.setText("강의실 가위바위보");
        status.setText("네 명이 준비하면 대진을 시작합니다.");
        remove(status);
        JPanel arena = new JPanel(new GridLayout(1, 3, 12, 0));
        rpsLeft = new JLabel("대기", SwingConstants.CENTER);
        rpsRight = new JLabel("대기", SwingConstants.CENTER);
        rpsLeft.setFont(rpsLeft.getFont().deriveFont(Font.BOLD, 64f));
        rpsRight.setFont(rpsRight.getFont().deriveFont(Font.BOLD, 64f));
        arena.add(rpsLeft);
        arena.add(status);
        arena.add(rpsRight);
        add(arena, BorderLayout.CENTER);
        readyButton();
    }

    private void bookFlip() {
        title.setText("전공책 빨리 넘기기");
        showIllustration("book/idle", 190, BorderLayout.SOUTH);
        scoreboard.setForeground(Theme.INK);
        scoreboard.setFont(Theme.BOLD);
        status.setText("네 명이 준비하면 10초 동안 동시에 책을 넘깁니다.");
        for (int id = 1; id <= 4; id++) bookCounts.put(id, 0);
        bookCount(myId, 0);
        readyButton();
    }

    private void classroomKeys() {
        title.setText("강의실 열쇠 찾기");
        showIllustration(null, 0, BorderLayout.NORTH);
        keyAnswers = ClassroomKeyGame.generateAnswers(random);
        status.setText("강의실 3곳을 먼저 열면 순위를 얻습니다. 3위까지 정해지면 종료합니다.");
        readyButton();
    }

    private JButton primaryButton(String label) {
        ActionButton button = new ActionButton(label, ACTION, Color.WHITE) {
            @Override protected void paintComponent(Graphics graphics) {
                graphics.setColor(!isEnabled() ? Theme.MUTED
                    : getModel().isPressed() ? ACTION.darker() : ACTION);
                graphics.fillRoundRect(0, 0, getWidth(), getHeight(), 18, 18);
                super.paintComponent(graphics);
            }
        };
        button.setOpaque(false);
        button.setContentAreaFilled(false);
        button.setPreferredSize(new Dimension(181, 42));
        return button;
    }

    private void showIllustration(String image, int size, String statusPosition) {
        remove(status);
        artCenter.setOpaque(false);
        artCenter.add(status, statusPosition);
        artCenter.add(illustration, BorderLayout.CENTER);
        add(artCenter, BorderLayout.CENTER);
        if (image != null) illustration.setIcon(MiniGameArt.icon(image, size));
    }

    private void animatePage() {
        long now = System.nanoTime();
        boolean rapid = lastPageFlip != 0 && now - lastPageFlip < 190_000_000L;
        lastPageFlip = now;
        illustration.setIcon(MiniGameArt.icon(rapid ? "book/rapid" : "book/flip", 190));
        if (artTimer == null) {
            artTimer = new Timer(180, event -> illustration.setIcon(MiniGameArt.icon("book/idle", 190)));
            artTimer.setRepeats(false);
        }
        artTimer.restart();
    }

    private void drawKeys() {
        clearButtons();
        buttons.setLayout(new BorderLayout(0, 2));
        int openedCount = 0;
        for (boolean opened : roomsOpened) if (opened) openedCount++;
        status.setText("시도 " + keyAttempts + "회  ·  열린 강의실 "
            + openedCount + "/3");
        JPanel roomButtons = new JPanel(new GridLayout(1, 3, 6, 0));
        roomButtons.setOpaque(false);
        for (int i = 0; i < 3; i++) {
            final int room = i;
            JButton button = new JButton("강의실 " + (char) ('A' + i)
                + (i == selectedRoom ? " ✓" : ""));
            var door = MiniGameArt.icon(roomsOpened[i] ? "room/open" : "room/closed", 96);
            button.setIcon(door);
            button.setDisabledIcon(door);
            button.setVerticalTextPosition(SwingConstants.BOTTOM);
            button.setHorizontalTextPosition(SwingConstants.CENTER);
            styleArtChoice(button, i == selectedRoom);
            button.setEnabled(!roomsOpened[i]);
            button.addActionListener(event -> {
                selectedRoom = room;
                selectedKey = -1;
                drawKeys();
            });
            roomButtons.add(button);
        }
        var previous = ((BorderLayout) artCenter.getLayout()).getLayoutComponent(BorderLayout.CENTER);
        if (previous != null) artCenter.remove(previous);
        artCenter.add(roomButtons, BorderLayout.CENTER);
        artCenter.revalidate();
        artCenter.repaint();
        JPanel keyButtons = new JPanel(new GridLayout(1, 6, 6, 0));
        keyButtons.setOpaque(false);
        for (int i = 0; i < 6; i++) {
            final int key = i;
            boolean failed = selectedRoom >= 0 && failedKeys[selectedRoom][i];
            JButton button = new JButton((i + 1) + (failed ? " ×" : ""));
            var keyIcon = MiniGameArt.icon("room/key" + (i + 1), 37);
            button.setIcon(keyIcon);
            if (!keysUsed[i] && !failed) button.setDisabledIcon(keyIcon);
            styleArtChoice(button, i == selectedKey);
            button.setEnabled(selectedRoom >= 0 && !keysUsed[i]
                && !failedKeys[selectedRoom][i]);
            button.addActionListener(event -> {
                selectedKey = key;
                drawKeys();
            });
            keyButtons.add(button);
        }
        buttons.add(keyButtons, BorderLayout.NORTH);
        JButton attempt = primaryButton("열쇠 사용");
        attempt.setEnabled(selectedKey >= 0);
        attempt.addActionListener(event -> tryKey());
        JPanel actionRow = new JPanel();
        actionRow.setOpaque(false);
        actionRow.add(attempt);
        buttons.add(actionRow, BorderLayout.SOUTH);
        buttons.revalidate();
        buttons.repaint();
    }

    private void styleArtChoice(JButton button, boolean selected) {
        button.setContentAreaFilled(selected);
        button.setBackground(new Color(218, 232, 250));
        button.setForeground(Theme.INK);
        button.setFont(Theme.BOLD);
        button.setMargin(new java.awt.Insets(0, 0, 0, 0));
        button.setBorderPainted(false);
    }

    private void tryKey() {
        if (selectedRoom < 0 || selectedKey < 0) return;
        keyAttempts++;
        if (ClassroomKeyGame.matches(keyAnswers, selectedRoom, selectedKey)) {
            int openingRoom = selectedRoom;
            roomsOpened[selectedRoom] = true;
            keysUsed[selectedKey] = true;
            selectedRoom = -1;
            selectedKey = -1;
            drawKeys();
            JPanel doors = (JPanel) ((BorderLayout) artCenter.getLayout()).getLayoutComponent(BorderLayout.CENTER);
            animateDoor((JButton) doors.getComponent(openingRoom));
            if (roomsOpened[0] && roomsOpened[1] && roomsOpened[2]) finish(keyAttempts);
            return;
        } else {
            failedKeys[selectedRoom][selectedKey] = true;
        }
        selectedKey = -1;
        drawKeys();
    }

    private void animateDoor(JButton door) {
        var closed = MiniGameArt.icon("room/closed", 96);
        var open = MiniGameArt.icon("room/open", 96);
        long start = System.nanoTime();
        door.setDisabledIcon(new javax.swing.Icon() {
            public int getIconWidth() { return 96; }
            public int getIconHeight() { return 96; }
            public void paintIcon(java.awt.Component component, Graphics graphics, int x, int y) {
                closed.paintIcon(component, graphics, x, y);
                double progress = Math.min(1, (System.nanoTime() - start) / 300_000_000.0);
                Graphics reveal = graphics.create();
                reveal.clipRect(x, y, (int) (96 * progress), 96);
                // Composite against the panel so the old door cannot show through transparent pixels.
                reveal.setColor(Theme.CREAM);
                reveal.fillRect(x, y, 96, 96);
                open.paintIcon(component, reveal, x, y);
                reveal.dispose();
            }
        });
        Timer animation = new Timer(16, event -> {
            door.repaint();
            if (System.nanoTime() - start >= 300_000_000L) {
                door.setDisabledIcon(open);
                ((Timer) event.getSource()).stop();
            }
        });
        animation.start();
    }

    private void rhythm() {
        title.setText("캠퍼스 리듬게임 · SPACE");
        status.setText("같은 채보를 보며 자기 레인의 노트에 Space를 누르세요.");
        remove(status);
        JPanel center = new JPanel(new BorderLayout());
        center.add(status, BorderLayout.NORTH);
        rhythmBoard = new RhythmBoard();
        center.add(rhythmBoard, BorderLayout.CENTER);
        add(center, BorderLayout.CENTER);
        readyButton();
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
            .put(KeyStroke.getKeyStroke("pressed SPACE"), "rhythm-hit");
        getActionMap().put("rhythm-hit", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) {
                if (rhythmKeyDown) return;
                rhythmKeyDown = true;
                rhythmHit(myId - 1);
            }
        });
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
            .put(KeyStroke.getKeyStroke("released SPACE"), "rhythm-release");
        getActionMap().put("rhythm-release", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { rhythmKeyDown = false; }
        });
    }

    private void rhythmTick() {
        long elapsed = (System.nanoTime() - rhythmStart) / 1_000_000;
        if (elapsed < 0) {
            status.setText("시작까지 " + ((-elapsed + 999) / 1000) + "초");
            rhythmBoard.repaint();
            return;
        }
        if (rhythmAudio != null && !audioStarted) {
            audioStarted = true;
            rhythmAudio.setMicrosecondPosition(Math.min(elapsed * 1000, rhythmAudio.getMicrosecondLength()));
            rhythmAudio.start();
        }
        if (elapsed >= 15000) {
            timer.stop();
            timer = null;
            if (rhythmAudio != null) rhythmAudio.stop();
            finish(rhythmPerfect + rhythmGood);
            return;
        }
        for (int i = 0; i < RHYTHM_CHART.length; i++) {
            if (!notesJudged[i] && RHYTHM_CHART[i].lane() == myId - 1
                    && elapsed > RHYTHM_CHART[i].time() + 200) {
                notesJudged[i] = true;
                rhythmMiss++;
                rhythmFeedback = "MISS";
                rhythmFeedbackAt = elapsed;
            }
        }
        status.setText("SPACE · " + (15 - elapsed / 1000) + "초 · PERFECT " + rhythmPerfect
            + " / GOOD " + rhythmGood + " / BAD " + rhythmBad + " / MISS " + rhythmMiss);
        rhythmBoard.repaint();
    }

    private void rhythmHit(int lane) {
        if (submitted || timer == null) return;
        long elapsed = (System.nanoTime() - rhythmStart) / 1_000_000;
        if (elapsed < 0 || elapsed >= 15000) return;
        if (elapsed - lastRhythmInput < 250) return;
        lastRhythmInput = elapsed;
        int closest = -1;
        long distance = 201;
        for (int i = 0; i < RHYTHM_CHART.length; i++) {
            long difference = Math.abs(elapsed - RHYTHM_CHART[i].time());
            if (!notesJudged[i] && RHYTHM_CHART[i].lane() == lane && difference < distance) {
                closest = i;
                distance = difference;
            }
        }
        if (closest >= 0) {
            notesJudged[closest] = true;
            if (distance <= 60) { rhythmPerfect++; rhythmFeedback = "PERFECT"; }
            else if (distance <= 130) { rhythmGood++; rhythmFeedback = "GOOD"; }
            else { rhythmBad++; rhythmFeedback = "BAD"; }
        } else { rhythmBad++; rhythmFeedback = "BAD"; }
        rhythmFeedbackAt = elapsed;
        rhythmBoard.repaint();
    }

    private final class RhythmBoard extends JPanel {
        RhythmBoard() { setBackground(new Color(28, 34, 49)); }

        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            int width = getWidth();
            int line = getHeight() - 65;
            Color[] colors = { new Color(93, 193, 255), new Color(136, 231, 178),
                new Color(255, 203, 104), new Color(231, 153, 249) };
            for (int lane = 0; lane < 4; lane++) {
                int left = lane * width / 4;
                int right = (lane + 1) * width / 4;
                if (lane == myId - 1) {
                    graphics.setColor(new Color(50, 59, 83));
                    graphics.fillRect(left, 0, right - left, getHeight());
                }
                graphics.setColor(colors[lane]);
                graphics.drawLine(left, line, right - 2, line);
                graphics.drawString(lane == myId - 1 ? "내 레인 · SPACE" : (lane + 1) + "번 참가자",
                    left + 12, line + 28);
            }
            if (rhythmStart == 0) return;
            double elapsed = (System.nanoTime() - rhythmStart) / 1_000_000.0;
            if (!rhythmFeedback.isEmpty() && elapsed - rhythmFeedbackAt < 600) {
                graphics.setFont(graphics.getFont().deriveFont(java.awt.Font.BOLD, 20f));
                graphics.setColor(rhythmFeedback.equals("PERFECT") ? Color.YELLOW
                    : rhythmFeedback.equals("GOOD") ? Color.GREEN : Color.PINK);
                graphics.drawString(rhythmFeedback, (myId - 1) * width / 4 + 12, line - 35);
            }
            for (int i = 0; i < RHYTHM_CHART.length; i++) {
                CampusRhythmGame.Note note = RHYTHM_CHART[i];
                double until = note.time() - elapsed;
                if (notesJudged[i] || until > 1200 || until < -250) continue;
                int left = note.lane() * width / 4;
                int y = line - (int) (until * line / 1200);
                graphics.setColor(colors[note.lane()]);
                graphics.fillRoundRect(left + 12, y - 8, width / 4 - 24, 16, 8, 8);
            }
        }
    }

    private void prepareRhythmAudio() {
        try {
            int rate = 16000;
            int samplesPerBeat = rate * CampusRhythmGame.BEAT / 1000;
            double[] melody = CampusRhythmGame.MELODY;
            byte[] pcm = new byte[rate * 15];
            for (int i = 0; i < pcm.length; i++) {
                double beatTime = (i % samplesPerBeat) / (double) rate;
                int beat = i / samplesPerBeat;
                double pitch = melody[beat % melody.length];
                double attack = Math.min(1, beatTime * 120);
                pcm[i] = (byte) (attack * (52 * Math.exp(-8 * beatTime)
                    * Math.sin(2 * Math.PI * pitch * beatTime)
                    + 27 * Math.exp(-30 * beatTime) * Math.sin(2 * Math.PI * 68 * beatTime)));
            }
            rhythmAudio = AudioSystem.getClip();
            rhythmAudio.open(new AudioFormat(rate, 8, 1, true, false), pcm, 0, pcm.length);
        } catch (Exception unavailable) {
            if (rhythmAudio != null) rhythmAudio.close();
            rhythmAudio = null;
        }
    }

    private void finish(int score) {
        if (submitted) return;
        submitted = true;
        clearButtons();
        if (gameId == 1) {
            illustration.setIcon(MiniGameArt.icon("enroll/success", 182));
            status.setForeground(new Color(28, 122, 69));
            status.setFont(Theme.BOLD);
        }
        status.setText("기록 " + score + (gameId == 1 ? "ms" : "")
            + " 제출 완료. 다른 플레이어를 기다리는 중...");
        send.accept("MINIGAME_SCORE " + score);
    }

    private void readyButton() {
        button("준비", () -> {
            clearButtons();
            status.setText("다른 플레이어의 준비를 기다리는 중...");
            send.accept("MINIGAME_READY");
        });
    }

    public void readyCount(int ready, int total) {
        status.setText("준비 완료 " + ready + "/" + total + "명");
    }

    public void start(int delay) {
        clearButtons();
        if (gameId == 2) {
            status.setText("곧 대진을 시작합니다.");
            return;
        }
        if (gameId == 4) {
            status.setText("열쇠 찾기 시작까지 3초");
            timer = new Timer(delay, event -> {
                timer.stop();
                timer = null;
                drawKeys();
            });
            timer.setRepeats(false);
            timer.start();
            return;
        }
        if (gameId == 1) {
            status.setText("READY · 곧 GO가 표시됩니다.");
            return;
        }
        if (gameId == 3) {
            status.setText("책 넘기기 시작까지 3초");
            timer = new Timer(delay, event -> {
                timer.stop();
                timer = null;
                clicks = 0;
                bookDeadline = System.nanoTime() + 10_000_000_000L;
                status.setText("넘긴 페이지: 0");
                button("책 넘기기", () -> {
                    if (submitted) return;
                    if (System.nanoTime() >= bookDeadline) {
                        finish(clicks);
                        return;
                    }
                    status.setText("넘긴 페이지: " + ++clicks);
                    animatePage();
                    bookCount(myId, clicks);
                    send.accept("MINIGAME_COUNT " + clicks);
                });
                timer = new Timer(10000, end -> {
                    timer.stop();
                    timer = null;
                    finish(clicks);
                });
                timer.setRepeats(false);
                timer.start();
            });
            timer.setRepeats(false);
            timer.start();
            return;
        }
        if (gameId == 5) {
            rhythmStart = System.nanoTime() + delay * 1_000_000L;
            prepareRhythmAudio();
            timer = new Timer(20, event -> rhythmTick());
            timer.start();
        }
    }

    public void go() {
        if (gameId != 1 || submitted || goTime != 0) return;
        status.setText("GO!");
        status.setForeground(new Color(191, 57, 36));
        status.setFont(Theme.TITLE);
        illustration.setIcon(MiniGameArt.icon("enroll/go", 182));
        artCenter.doLayout();
        artCenter.paintImmediately(0, 0, artCenter.getWidth(), artCenter.getHeight());
        goTime = System.nanoTime();
        button("수강 신청", () -> finish((int) Math.min(100000,
            (System.nanoTime() - goTime) / 1_000_000)));
    }

    public void bookCount(int playerId, int count) {
        if (playerId == myId) count = Math.max(count, clicks);
        bookCounts.put(playerId, count);
        StringBuilder ranking = new StringBuilder("<html><b>실시간 순위</b><br>");
        var ordered = bookCounts.entrySet().stream()
            .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
            .toList();
        for (int i = 0; i < ordered.size(); i++) {
            var entry = ordered.get(i);
            ranking.append(i + 1).append(". ").append(playerName.apply(entry.getKey()))
                .append(" ").append(entry.getValue()).append("회<br>");
        }
        scoreboard.setText(ranking.append("</html>").toString());
    }

    public void rpsMatch(int number, int first, int second) {
        rpsFirst = first;
        rpsSecond = second;
        clearButtons();
        title.setText(number == 3 ? "가위바위보 3·4위 결정전"
            : number == 4 ? "가위바위보 결승전"
            : "가위바위보 준결승 " + number + "/2");
        rpsLeft.setText("대기");
        rpsRight.setText("대기");
        status.setText(playerName.apply(first) + "  VS  " + playerName.apply(second) + " · 선택 대기 중");
        if (myId == first || myId == second) {
            buttons.setLayout(new GridLayout(1, 3, 8, 8));
            String[] labels = { "가위", "바위", "보" };
            for (int choice = 0; choice < 3; choice++) {
                final int selected = choice;
                button(labels[choice], () -> {
                    clearButtons();
                    if (myId == first) rpsLeft.setText(labels[selected]);
                    else rpsRight.setText(labels[selected]);
                    status.setText("선택 완료 · 상대 선택을 기다리는 중");
                    send.accept("RPS_CHOICE " + selected);
                });
            }
        } else {
            status.setText(playerName.apply(first) + "  VS  " + playerName.apply(second)
                + " · 관전 중");
        }
    }

    public void rpsLocked(int playerId) {
        if (playerId == rpsFirst || playerId == rpsSecond) {
            scoreboard.setText(playerName.apply(playerId) + " 선택 완료");
        }
    }

    public void rpsReveal(int first, int firstChoice, int second, int secondChoice, int winner) {
        String[] choices = { "가위", "바위", "보" };
        scoreboard.setText("");
        rpsLeft.setText(choices[firstChoice]);
        rpsRight.setText(choices[secondChoice]);
        status.setText(playerName.apply(first) + " (" + choices[firstChoice] + ")  VS  "
            + playerName.apply(second) + " (" + choices[secondChoice] + ")");
        scoreboard.setText(winner == 0 ? "무승부 · 재경기" : playerName.apply(winner) + " 승리");
    }

    public void showWaiting(int count, int total) {
        if (submitted) status.setText("기록 제출 완료. " + count + "/" + total
            + "명 완료, 기다리는 중...");
    }

    public void showResults(String heading, java.util.List<JLabel> results) {
        if (timer != null) timer.stop();
        if (rhythmAudio != null) rhythmAudio.stop();
        clearButtons();
        title.setText(heading);
        BorderLayout layout = (BorderLayout) getLayout();
        for (String slot : new String[] {BorderLayout.CENTER, BorderLayout.WEST}) {
            java.awt.Component old = layout.getLayoutComponent(slot);
            if (old != null) remove(old);
        }
        JPanel ranking = LobbyPresentation.card(new GridLayout(0, 1, 0, 2));
        results.forEach(ranking::add);
        add(new javax.swing.JScrollPane(ranking), BorderLayout.CENTER);
        JButton back = new ActionButton("보드로 돌아가기");
        back.addActionListener(event -> {
            stopGame();
            onReturn.run();
        });
        buttons.add(back);
        buttons.revalidate();
        buttons.repaint();
    }

    public void stopGame() {
        if (timer != null) timer.stop();
        if (artTimer != null) artTimer.stop();
        if (rhythmAudio != null) {
            rhythmAudio.stop();
            rhythmAudio.close();
            rhythmAudio = null;
        }
    }
}
