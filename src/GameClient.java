import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

public class GameClient extends JFrame {
    private final JTextField hostField = new JTextField("localhost", 12);
    private final JTextField portField = new JTextField("5000", 5);
    private final JTextField roomCodeField = new JTextField(3);
    private final JTextField nameField = new JTextField(10);
    private final JComboBox<String> characterBox = new JComboBox<>(new String[] {
        "캐릭터 선택", "상찌", "한성냥이", "상상부기", "꼬꼬&꾸꾸"
    });
    private final JButton createButton = new JButton("방 만들기");
    private final JButton joinButton = new JButton("방 참가하기");
    private final JButton readyButton = new JButton("준비");
    private final JButton startButton = new JButton("게임 시작");
    private final JButton leaveButton = new JButton("방 나가기");
    private final JTextArea messages = new JTextArea(18, 28);
    private final BoardGamePanel boardPanel = new BoardGamePanel();
    private final JLayeredPane gameArea = new JLayeredPane();
    private final JProgressBar actionBar = new JProgressBar(0, 1000);
    private final JTextField chatField = new JTextField(32);
    private final JButton chatButton = new JButton("보내기");
    private final CardLayout topLayout = new CardLayout();
    private final JPanel topCards = new JPanel(topLayout);
    private final CardLayout viewLayout = new CardLayout();
    private final JPanel viewCards = new JPanel(viewLayout);
    private final JLabel lobbyTitle = new JLabel("방을 만들거나 참가하세요.", JLabel.CENTER);
    private final JTextArea lobbyPlayers = new JTextArea(8, 24);
    private final JLabel roomLabel = new JLabel("방 코드 확인 중");
    private final JLabel walletLabel = new JLabel("코인: - / 트로피: -");
    private final JLabel endingWinner = new JLabel("", JLabel.CENTER);
    private final JTextArea endingRanks = new JTextArea();

    private Socket socket;
    private DataOutputStream out;
    private int myId;
    private int lastCharacterChoice;
    private int confirmedCharacter;
    private int hostId;
    private boolean gameStarted;
    private NetworkMiniGamePanel miniGamePanel;
    private EventCardPanel eventPanel;
    private JPanel trophyPanel;
    private EventDeck events;
    private boolean suppressCharacterEvents;
    private final Map<Integer, Integer> chosenCharacters = new HashMap<>();
    private final Map<Integer, String> playerNames = new HashMap<>();
    private final Set<Integer> joinedPlayers = new HashSet<>();
    private final Set<Integer> readyPlayers = new HashSet<>();
    private volatile boolean leavingRoom;
    private final ArrayDeque<String> pendingGameMessages = new ArrayDeque<>();
    private final Map<String, Long> timerArrivals = new HashMap<>();
    private Timer rollTimer;
    private Timer holdTimer;
    private Timer moveTimer;
    private boolean rolling;
    private Timer actionBarTimer;
    private long actionDeadline;
    private long actionDuration;
    private String actionLabel;
    private long actionBarVersion;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new GameClient().setVisible(true));
    }

    private GameClient() {
        try {
            events = new EventDeck(Path.of("assets/board/event_cards.csv"),
                Path.of("assets/board/board_tiles_preset.csv"));
        } catch (Exception error) {
            System.err.println("Event cards load failed: " + error.getMessage());
        }
        setTitle("공강파티 클라이언트");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout());

        JPanel entrance = new JPanel(new FlowLayout());
        entrance.add(new JLabel("서버"));
        entrance.add(hostField);
        entrance.add(new JLabel("포트"));
        entrance.add(portField);
        entrance.add(new JLabel("방 코드"));
        entrance.add(roomCodeField);
        entrance.add(new JLabel("이름"));
        entrance.add(nameField);
        entrance.add(createButton);
        entrance.add(joinButton);

        JPanel lobby = new JPanel(new FlowLayout());
        lobby.add(roomLabel);
        lobby.add(new JLabel("캐릭터"));
        lobby.add(characterBox);
        lobby.add(readyButton);
        lobby.add(startButton);
        lobby.add(leaveButton);
        lobby.add(walletLabel);

        topCards.add(entrance, "entrance");
        topCards.add(lobby, "lobby");
        add(topCards, BorderLayout.NORTH);

        messages.setEditable(false);
        lobbyPlayers.setEditable(false);
        lobbyPlayers.setBackground(new Color(242, 246, 252));
        JPanel lobbyView = new JPanel(new BorderLayout(12, 12));
        lobbyView.setBackground(new Color(242, 246, 252));
        lobbyView.add(lobbyTitle, BorderLayout.NORTH);
        lobbyView.add(lobbyPlayers, BorderLayout.CENTER);
        viewCards.add(lobbyView, "lobby");
        JPanel endingView = new JPanel(new BorderLayout(16, 16));
        endingView.setBackground(new Color(242, 246, 252));
        JPanel endingHeader = new JPanel(new java.awt.GridLayout(2, 1, 0, 12));
        endingHeader.setOpaque(false);
        JLabel endingTitle = new JLabel("게임 종료", JLabel.CENTER);
        endingTitle.setFont(endingTitle.getFont().deriveFont(Font.BOLD, 30f));
        endingWinner.setFont(endingWinner.getFont().deriveFont(Font.BOLD, 23f));
        endingHeader.add(endingTitle);
        endingHeader.add(endingWinner);
        endingRanks.setEditable(false);
        endingRanks.setFont(endingRanks.getFont().deriveFont(Font.PLAIN, 21f));
        endingRanks.setBackground(endingView.getBackground());
        endingRanks.setMargin(new java.awt.Insets(24, 35, 24, 20));
        JButton endingBack = new JButton("로비로 돌아가기");
        endingBack.addActionListener(event -> {
            viewLayout.show(viewCards, "lobby");
            readyButton.setEnabled(characterBox.getSelectedIndex() > 0);
            refreshLobby();
        });
        endingView.add(endingHeader, BorderLayout.NORTH);
        endingView.add(new JScrollPane(endingRanks), BorderLayout.CENTER);
        endingView.add(endingBack, BorderLayout.SOUTH);
        viewCards.add(endingView, "ending");
        gameArea.setPreferredSize(new Dimension(680, 680));
        gameArea.add(boardPanel, JLayeredPane.DEFAULT_LAYER);
        actionBar.setStringPainted(true);
        actionBar.setForeground(new Color(58, 139, 218));
        actionBar.setVisible(false);
        gameArea.add(actionBar, JLayeredPane.DRAG_LAYER);
        gameArea.addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent event) {
                boardPanel.setBounds(0, 0, gameArea.getWidth(), gameArea.getHeight());
                actionBar.setBounds(20, gameArea.getHeight() - 38, gameArea.getWidth() - 40, 26);
                if (miniGamePanel != null && miniGamePanel.getParent() == gameArea) {
                    int width = Math.min(miniGamePanel.getPreferredSize().width,
                        gameArea.getWidth() - 24);
                    int height = Math.min(miniGamePanel.getPreferredSize().height,
                        gameArea.getHeight() - 24);
                    miniGamePanel.setBounds((gameArea.getWidth() - width) / 2,
                        (gameArea.getHeight() - height) / 2, width, height);
                }
                if (eventPanel != null && eventPanel.getParent() == gameArea) {
                    int width = Math.min(eventPanel.getPreferredSize().width,
                        gameArea.getWidth() - 24);
                    int height = Math.min(eventPanel.getPreferredSize().height,
                        gameArea.getHeight() - 24);
                    eventPanel.setBounds((gameArea.getWidth() - width) / 2,
                        (gameArea.getHeight() - height) / 2, width, height);
                }
                if (trophyPanel != null && trophyPanel.getParent() == gameArea)
                    trophyPanel.setBounds((gameArea.getWidth() - 440) / 2,
                        (gameArea.getHeight() - 180) / 2, 440, 180);
            }
        });
        viewCards.add(gameArea, "game");
        viewLayout.show(viewCards, "lobby");
        JSplitPane content = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
            viewCards, new JScrollPane(messages));
        content.setResizeWeight(0.7);
        add(content, BorderLayout.CENTER);
        JPanel bottom = new JPanel(new FlowLayout());
        bottom.add(chatField);
        bottom.add(chatButton);
        add(bottom, BorderLayout.SOUTH);

        readyButton.setEnabled(false);
        startButton.setVisible(false);
        boardPanel.setRollAction(() -> send("ROLL"));
        boardPanel.setChoiceAction(target -> send("CHOOSE " + target));
        chatButton.setEnabled(false);

        createButton.addActionListener(e -> connect(true));
        joinButton.addActionListener(e -> connect(false));
        characterBox.setRenderer((list, value, index, selected, focused) -> {
            JLabel label = (JLabel) new DefaultListCellRenderer()
                .getListCellRendererComponent(list, value, index, selected, focused);
            int character = index < 0 ? characterBox.getSelectedIndex() : index;
            if (character > 0 && takenByOther(character)) {
                label.setForeground(Color.GRAY);
                label.setText(value + " (선택 불가)");
            }
            return label;
        });

        characterBox.addActionListener(e -> {
            if (suppressCharacterEvents) return;
            int choice = characterBox.getSelectedIndex();
            if (takenByOther(choice) || (choice == 0 && lastCharacterChoice > 0)) {
                suppressCharacterEvents = true;
                characterBox.setSelectedIndex(lastCharacterChoice);
                suppressCharacterEvents = false;
            } else if (out != null && choice > 0) {
                lastCharacterChoice = choice;
                readyButton.setEnabled(false);
                send("CHAR " + choice);
            }
        });
        readyButton.addActionListener(e -> send("READY"));
        startButton.addActionListener(e -> {
            send("BEGIN");
            startButton.setEnabled(false);
        });
        leaveButton.addActionListener(e -> leaveRoom());
        chatField.addActionListener(e -> sendChat());
        chatButton.addActionListener(e -> sendChat());

        pack();
        setLocationRelativeTo(null);
    }

    private void connect(boolean createRoom) {
        String host = hostField.getText().trim();
        String roomCode = roomCodeField.getText().trim();
        String name = nameField.getText().trim();

        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
            if (port < 1 || port > 65535) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this, "포트는 1~65535 사이의 숫자로 입력하세요.");
            return;
        }

        if (host.isEmpty() || (!createRoom && !roomCode.matches("[1-9]\\d{2}")) || name.isEmpty() || name.matches(".*\\s.*")) {
            JOptionPane.showMessageDialog(this, "서버 주소와 공백 없는 이름을 입력하세요. 방 참가에는 3자리 코드도 필요합니다.");
            return;
        }

        createButton.setEnabled(false);
        joinButton.setEnabled(false);
        leavingRoom = false;
        new Thread(() -> receive(host, port, roomCode, name, createRoom), "server-reader").start();
    }

    private void receive(String host, int port, String roomCode, String name, boolean createRoom) {
        try (Socket connection = new Socket(host, port);
             DataInputStream in = new DataInputStream(connection.getInputStream());
             DataOutputStream writer = new DataOutputStream(connection.getOutputStream())) {
            writer.writeUTF(createRoom ? "CREATE_ROOM" : "JOINROOM " + roomCode);
            writer.flush();

            String welcome = in.readUTF();
            if (!welcome.startsWith("WELCOME ")) {
                SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this,
                    "방에 입장하지 못했습니다: " + welcome));
                return;
            }

            SwingUtilities.invokeLater(() -> {
                socket = connection;
                out = writer;
                readyButton.setEnabled(false);
                chatButton.setEnabled(true);
                hostField.setEnabled(false);
                portField.setEnabled(false);
                roomCodeField.setEnabled(false);
                nameField.setEnabled(false);
                roomLabel.setText(createRoom ? "방 코드 발급 중" : "방 코드: " + roomCode);
                topLayout.show(topCards, "lobby");
                lobbyTitle.setText("방 코드: " + (createRoom ? "발급 중" : roomCode));
                showMessage(welcome);
            });

            writer.writeUTF("NAME " + name);
            writer.flush();

            while (true) {
                String message = in.readUTF();
                SwingUtilities.invokeLater(() -> showMessage(message));
            }
        } catch (IOException e) {
            if (!leavingRoom) {
                SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this,
                    "연결 오류: " + e.getMessage()));
            }
        } finally {
            SwingUtilities.invokeLater(() -> {
                socket = null;
                out = null;
                myId = 0;
                hostId = 0;
                gameStarted = false;
                hideMiniGame();
                hideEvent();
                topLayout.show(topCards, "entrance");
                viewLayout.show(viewCards, "lobby");
                lobbyTitle.setText("방을 만들거나 참가하세요.");

                lastCharacterChoice = 0;
                confirmedCharacter = 0;
                chosenCharacters.clear();
                playerNames.clear();
                joinedPlayers.clear();
                readyPlayers.clear();
                lobbyPlayers.setText("");
                boardPanel.clearGame();
                stopRollAnimation();
                suppressCharacterEvents = true;
                characterBox.setSelectedIndex(0);
                suppressCharacterEvents = false;

                createButton.setEnabled(true);
                joinButton.setEnabled(true);
                leaveButton.setEnabled(true);
                readyButton.setEnabled(false);
                startButton.setVisible(false);
                startButton.setEnabled(false);
                walletLabel.setText("코인: - / 트로피: -");
                boardPanel.setRollAvailable(false);
                chatButton.setEnabled(false);
                hostField.setEnabled(true);
                portField.setEnabled(true);
                roomCodeField.setEnabled(true);
                nameField.setEnabled(true);
                characterBox.setEnabled(true);

                leavingRoom = false;
            });
        }
    }

    private void leaveRoom() {
        if (socket == null) return;
        leavingRoom = true;
        leaveButton.setEnabled(false);

        try {
            socket.close();
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "방 나가기 오류: " + e.getMessage());
        }
    }

    private void showMessage(String message) {
        if (message.startsWith("CHAT ")) {
            int endOfId = message.indexOf(' ', 5);
            if (endOfId > 5) {
                int id = Integer.parseInt(message.substring(5, endOfId));
                messages.append(playerNames.getOrDefault(id, id + "번 플레이어") + ": "
                    + message.substring(endOfId + 1) + "\n");
                messages.setCaretPosition(messages.getDocument().getLength());
            }
        }

        if (message.startsWith("ACTION_TIMER "))
            timerArrivals.put(message, System.currentTimeMillis());

        updateLobby(message);
        if (rolling && isGameProgress(message)) pendingGameMessages.add(message);
        else updateGame(message);

    }

    private static boolean isGameProgress(String message) {
        return message.startsWith("MOVE ") || message.startsWith("CHOICE ")
            || message.startsWith("TURN ") || message.startsWith("TROPHY ")
            || message.startsWith("TROPHY_OFFER ") || message.startsWith("STATUS ")
            || message.startsWith("MINIGAME ") || message.startsWith("EVENT ")
            || message.startsWith("EVENT_DONE ") || message.startsWith("FESTIVAL_")
            || message.startsWith("ACTION_TIMER ")
            || message.startsWith("END ")
            || message.startsWith("STOP ");
    }

    private void stopRollAnimation() {
        if (rollTimer != null) rollTimer.stop();
        if (holdTimer != null) holdTimer.stop();
        if (moveTimer != null) moveTimer.stop();
        pendingGameMessages.clear();
        timerArrivals.clear();
        rolling = false;
    }

    private void showActionTimer(String message) {
        String[] parts = message.split(" ");
        if (Integer.parseInt(parts[2]) != myId) return;
        actionLabel = switch (parts[1]) {
            case "ROLL" -> "주사위 굴리기";
            case "CHOICE" -> "이동 경로 선택";
            case "TROPHY" -> "트로피 구매 선택";
            case "EVENT" -> "이벤트 확인";
            case "READY" -> "미니게임 준비";
            case "RPS" -> "가위바위보 선택";
            default -> "미니게임 진행";
        };
        actionDuration = Integer.parseInt(parts[3]) * 1000L;
        long remaining = Long.parseLong(parts[4]) - Long.parseLong(parts[5]);
        actionDeadline = timerArrivals.getOrDefault(message, System.currentTimeMillis()) + remaining;
        timerArrivals.remove(message);
        actionBarVersion++;
        if (actionBarTimer != null) actionBarTimer.stop();
        actionBarTimer = new Timer(50, event -> updateActionBar());
        actionBarTimer.start();
        updateActionBar();
    }

    private void updateActionBar() {
        long remaining = Math.max(0, actionDeadline - System.currentTimeMillis());
        actionBar.setValue((int) (1000 * (actionDuration - remaining) / actionDuration));
        actionBar.setString(actionLabel + "  " + ((remaining + 999) / 1000) + "초");
        actionBar.setVisible(true);
        if (remaining == 0 && actionBarTimer != null) {
            actionBarTimer.stop();
            actionBar.setString("자동 진행");
            long version = actionBarVersion;
            Timer hide = new Timer(250, event -> {
                ((Timer) event.getSource()).stop();
                if (actionBarVersion == version) hideActionBar();
            });
            hide.setRepeats(false);
            hide.start();
        }
    }

    private void hideActionBar() {
        actionBarVersion++;
        if (actionBarTimer != null) actionBarTimer.stop();
        actionBar.setVisible(false);
    }

    private void hideMiniGame() {
        if (miniGamePanel == null) return;
        miniGamePanel.stopGame();
        gameArea.remove(miniGamePanel);
        miniGamePanel = null;
        gameArea.repaint();
    }

    private void hideEvent() {
        if (eventPanel == null) return;
        gameArea.remove(eventPanel);
        eventPanel = null;
        gameArea.repaint();
    }

    private void hideTrophyOffer() {
        if (trophyPanel == null) return;
        gameArea.remove(trophyPanel);
        trophyPanel = null;
        gameArea.repaint();
    }

    private void showTrophyOffer(int tile, int price, int coins) {
        hideTrophyOffer();
        trophyPanel = new JPanel(new BorderLayout(12, 12));
        trophyPanel.setBackground(new Color(250, 248, 239));
        trophyPanel.setBorder(javax.swing.BorderFactory.createEmptyBorder(24, 24, 24, 24));
        trophyPanel.add(new JLabel("트로피 칸 " + tile + "번 · " + price + "코인", JLabel.CENTER),
            BorderLayout.NORTH);
        trophyPanel.add(new JLabel("보유 코인: " + coins, JLabel.CENTER), BorderLayout.CENTER);
        JPanel choices = new JPanel(new FlowLayout());
        JButton no = new JButton("구매 안 함");
        no.addActionListener(event -> { hideTrophyOffer(); send("BUY_TROPHY NO"); });
        choices.add(no);
        if (coins >= price) {
            JButton yes = new JButton("구매");
            yes.addActionListener(event -> { hideTrophyOffer(); send("BUY_TROPHY YES"); });
            choices.add(yes);
        }
        trophyPanel.add(choices, BorderLayout.SOUTH);
        gameArea.add(trophyPanel, JLayeredPane.POPUP_LAYER);
        trophyPanel.setBounds((gameArea.getWidth() - 440) / 2,
            (gameArea.getHeight() - 180) / 2, 440, 180);
        gameArea.repaint();
    }

    private void showEnding(String message) {
        String[] entries = message.substring(4).split(" ");
        Arrays.sort(entries, Comparator.comparingInt(entry -> Integer.parseInt(entry.split(":")[3])));
        StringJoiner winners = new StringJoiner(", ");
        int winnerCount = 0;
        StringBuilder standings = new StringBuilder();
        for (String entry : entries) {
            String[] fields = entry.split(":");
            int id = Integer.parseInt(fields[0]);
            int rank = Integer.parseInt(fields[3]);
            String name = playerNames.getOrDefault(id, id + "번 플레이어");
            if (rank == 1) {
                winners.add(name);
                winnerCount++;
            }
            standings.append(rank).append("위  ").append(name)
                .append("    트로피 ").append(fields[1]).append("개")
                .append("    코인 ").append(fields[2]).append("개\n\n");
        }
        endingWinner.setText((winnerCount > 1 ? "공동 우승: " : "우승: ")
            + winners);
        endingRanks.setText(standings.toString());
        endingRanks.setCaretPosition(0);
        viewLayout.show(viewCards, "ending");
    }

    private void animateRoll(int result) {
        stopRollAnimation();
        rolling = true;
        boardPanel.rollDie(result, 0);
        final int[] frame = {0};
        rollTimer = new Timer(33, event -> {
            if (++frame[0] < 36) {
                boardPanel.rollDie(result, frame[0] / 36.0);
                return;
            }
            rollTimer.stop();
            boardPanel.showDie(result);
            holdTimer = new Timer(350, done -> {
                ((Timer) done.getSource()).stop();
                rolling = false;
                moveTimer = new Timer(220, step -> {
                    if (pendingGameMessages.isEmpty()) {
                        moveTimer.stop();
                        return;
                    }
                    updateGame(pendingGameMessages.remove());
                });
                moveTimer.setInitialDelay(0);
                moveTimer.start();
            });
            holdTimer.setRepeats(false);
            holdTimer.start();
        });
        rollTimer.start();
    }

    // 서버가 확정한 참가자 정보를 화면에 반영한다.
    private void updateLobby(String message) {
        if (message.startsWith("WELCOME ")) {
            myId = Integer.parseInt(message.substring(8));
            joinedPlayers.add(myId);
        }

        if (message.startsWith("HOST ")) hostId = Integer.parseInt(message.substring(5));
        if (message.startsWith("JOIN ")) joinedPlayers.add(Integer.parseInt(message.substring(5)));
        if (message.startsWith("READY ")) readyPlayers.add(Integer.parseInt(message.substring(6)));
        if (message.startsWith("UNREADY ")) readyPlayers.remove(Integer.parseInt(message.substring(8)));

        if (message.startsWith("NAME ")) {
            String[] parts = message.split(" ", 3);
            if (parts.length == 3) playerNames.put(Integer.parseInt(parts[1]), parts[2]);
        }

        if (message.startsWith("CHAR ")) {
            String[] parts = message.split(" ");
            if (parts.length == 3) {
                int playerId = Integer.parseInt(parts[1]);
                int character = Integer.parseInt(parts[2]);
                chosenCharacters.put(playerId, character);
                if (playerId == myId) confirmedCharacter = character;
                characterBox.repaint();
            }
        }

        if (message.startsWith("LEAVE ")) {
            int playerId = Integer.parseInt(message.substring(6));
            chosenCharacters.remove(playerId);
            playerNames.remove(playerId);
            joinedPlayers.remove(playerId);
            readyPlayers.remove(playerId);
            boardPanel.removePlayer(playerId);
            characterBox.repaint();
        }

        if (message.startsWith("ROOM ")) {
            roomCodeField.setText(message.substring(5));
            roomLabel.setText("방 코드: " + message.substring(5));
            lobbyTitle.setText("방 코드: " + message.substring(5));
            JOptionPane.showMessageDialog(this, "방 코드: " + message.substring(5) + "\n다른 참가자에게 알려주세요.");
        }

        if (message.startsWith("CHAR " + myId + " ")) readyButton.setEnabled(true);
        if (message.equals("READY " + myId)) readyButton.setEnabled(false);
        if (message.equals("UNREADY " + myId)) readyButton.setEnabled(characterBox.getSelectedIndex() > 0);

        if (message.equals("ERROR INVALID_CHARACTER")) {
            suppressCharacterEvents = true;
            characterBox.setSelectedIndex(confirmedCharacter);
            suppressCharacterEvents = false;
            lastCharacterChoice = confirmedCharacter;
            readyButton.setEnabled(confirmedCharacter > 0);
            JOptionPane.showMessageDialog(this, "이미 선택한 캐릭터입니다. 다른 캐릭터를 고르세요.");
        }
        if (message.equals("ERROR NOT_READY")) {
            JOptionPane.showMessageDialog(this, "모든 플레이어가 준비해야 게임을 시작할 수 있습니다.");
        }
        refreshLobby();
    }

    private void refreshLobby() {
        StringBuilder summary = new StringBuilder();
        for (int id = 1; id <= 4; id++) {
            if (joinedPlayers.contains(id)) {
                summary.append(id).append("번  ")
                    .append(playerNames.getOrDefault(id, "이름 선택 중"))
                    .append(id == hostId ? "  [방장]" : "")
                    .append(readyPlayers.contains(id) ? "  [준비 완료]" : "  [대기]");
            } else {
                summary.append(id).append("번  빈자리");
            }
            summary.append('\n');
        }
        lobbyPlayers.setText(summary.toString());
        boolean host = myId != 0 && myId == hostId;
        startButton.setVisible(host && !gameStarted);
        startButton.setEnabled(host && !gameStarted && joinedPlayers.size() == 4
            && readyPlayers.containsAll(joinedPlayers));
    }

    // 턴 안내와 게임 종료 메시지에 따라 조작 가능 여부를 바꾼다.
    private void updateGame(String message) {
        if (message.startsWith("ACTION_TIMER ")) showActionTimer(message);
        if (message.startsWith("EVENT ")) {
            String[] parts = message.split(" ");
            int playerId = Integer.parseInt(parts[1]);
            EventDeck.Card card = events == null ? null : events.get(Integer.parseInt(parts[2]));
            if (card == null) card = new EventDeck.Card(Integer.parseInt(parts[2]),
                "이벤트", "이벤트 카드를 확인하세요.", "", 0);
            hideEvent();
            boardPanel.setRollAvailable(false);
            eventPanel = new EventCardPanel(card,
                playerNames.getOrDefault(playerId, playerId + "번 플레이어"),
                playerId == myId, () -> send("EVENT_ACK"));
            gameArea.add(eventPanel, JLayeredPane.POPUP_LAYER);
            int width = Math.min(eventPanel.getPreferredSize().width, gameArea.getWidth() - 24);
            int height = Math.min(eventPanel.getPreferredSize().height, gameArea.getHeight() - 24);
            eventPanel.setBounds((gameArea.getWidth() - width) / 2,
                (gameArea.getHeight() - height) / 2, width, height);
            gameArea.repaint();
        }
        if (message.startsWith("EVENT_DONE ")) hideEvent();
        if (message.startsWith("FESTIVAL_RULE ")) {
            String[] parts = message.split(" ");
            boardPanel.showFestivalRule(Integer.parseInt(parts[1]), parts[2].equals("ODD"));
        }
        if (message.startsWith("FESTIVAL_FAIL ")) {
            boardPanel.festivalFailed(Integer.parseInt(message.substring(14)));
        }
        if (message.startsWith("FESTIVAL_ESCAPE ")) {
            boardPanel.clearFestivalRule(Integer.parseInt(message.substring(16)));
        }
        if (message.startsWith("FESTIVAL_RETURN ")) {
            boardPanel.clearFestivalRule(Integer.parseInt(message.substring(16)));
        }
        if (message.startsWith("ROLL ")) {
            String[] parts = message.split(" ");
            animateRoll(Integer.parseInt(parts[2]));
        }
        if (message.startsWith("MINIGAME ")) {
            hideTrophyOffer();
            String[] parts = message.split(" ");
            hideMiniGame();
            boardPanel.setRollAvailable(false);
            miniGamePanel = new NetworkMiniGamePanel(Integer.parseInt(parts[1]),
                Integer.parseInt(parts[2]), myId, this::send,
                id -> playerNames.getOrDefault(id, id + "번 플레이어"), this::hideMiniGame);
            gameArea.add(miniGamePanel, JLayeredPane.POPUP_LAYER);
            int width = Math.min(miniGamePanel.getPreferredSize().width,
                gameArea.getWidth() - 24);
            int height = Math.min(miniGamePanel.getPreferredSize().height,
                gameArea.getHeight() - 24);
            miniGamePanel.setBounds((gameArea.getWidth() - width) / 2,
                (gameArea.getHeight() - height) / 2, width, height);
            gameArea.repaint();
        }
        if (message.startsWith("MINIGAME_READY_COUNT ") && miniGamePanel != null) {
            String[] parts = message.split(" ");
            miniGamePanel.readyCount(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
        }
        if (message.startsWith("MINIGAME_START ") && miniGamePanel != null) {
            miniGamePanel.start(Integer.parseInt(message.split(" ")[2]));
        }
        if (message.equals("MINIGAME_GO") && miniGamePanel != null) miniGamePanel.go();
        if (message.startsWith("MINIGAME_COUNT ") && miniGamePanel != null) {
            String[] parts = message.split(" ");
            miniGamePanel.bookCount(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
        }
        if (message.startsWith("RPS_MATCH ") && miniGamePanel != null) {
            String[] parts = message.split(" ");
            miniGamePanel.rpsMatch(Integer.parseInt(parts[1]),
                Integer.parseInt(parts[2]), Integer.parseInt(parts[3]));
        }
        if (message.startsWith("RPS_LOCKED ") && miniGamePanel != null) {
            miniGamePanel.rpsLocked(Integer.parseInt(message.substring(11)));
        }
        if (message.startsWith("RPS_REVEAL ") && miniGamePanel != null) {
            String[] parts = message.split(" ");
            miniGamePanel.rpsReveal(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]),
                Integer.parseInt(parts[3]), Integer.parseInt(parts[4]), Integer.parseInt(parts[5]));
        }
        if (message.startsWith("MINIGAME_WAIT ") && miniGamePanel != null) {
            String[] parts = message.split(" ");
            miniGamePanel.showWaiting(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
        }
        if (message.startsWith("MINIGAME_RESULT ") && miniGamePanel != null) {
            String[] parts = message.split(" ");
            int gameId = Integer.parseInt(parts[2]);
            String[] names = { "", "순발력", "가위바위보", "책 넘기기",
                "강의실 열쇠 찾기", "캠퍼스 리듬게임" };
            StringBuilder result = new StringBuilder(names[gameId] + " 결과<br>");
            for (int i = 3; i < parts.length; i++) {
                String[] entry = parts[i].split(":");
                int id = Integer.parseInt(entry[0]);
                int score = Integer.parseInt(entry[1]);
                result.append(playerNames.getOrDefault(id, id + "번 플레이어"))
                    .append(gameId == 2 ? "" : ": " + score
                        + (gameId == 1 ? "ms" : gameId == 3 ? "회" : gameId == 4 ? "회 시도"
                            : gameId == 5 ? "/8 성공" : ""))
                    .append(" / ").append(entry[2]).append("위 +")
                    .append(entry[3]).append("코인")
                    .append("<br>");
            }
            miniGamePanel.showResults(result.toString());
        }
        if (message.startsWith("STATUS ")) {
            String[] parts = message.split(" ");
            if (parts.length == 4 && Integer.parseInt(parts[1]) == myId) {
                walletLabel.setText("코인: " + parts[2] + " / 트로피: " + parts[3]);
            }
        }

        if (message.startsWith("TROPHY_OFFER ")) {
            String[] parts = message.split(" ");
            if (parts.length == 5 && Integer.parseInt(parts[1]) == myId) {
                int price = Integer.parseInt(parts[3]);
                int coins = Integer.parseInt(parts[4]);
                showTrophyOffer(Integer.parseInt(parts[2]), price, coins);
            }
        }

        if (message.equals("ERROR NOT_ENOUGH_COINS")) {
            JOptionPane.showMessageDialog(this, "트로피 구매에 필요한 코인이 부족합니다.");
        }

        if (message.startsWith("MOVE ")) {
            String[] parts = message.split(" ");
            if (parts.length == 3) boardPanel.setPlayerTile(
                Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
        }

        if (message.startsWith("TROPHY ")) {
            String tile = message.substring(7);
            boardPanel.setTrophyTile(tile.equals("NONE") ? null : Integer.parseInt(tile));
        }

        if (message.startsWith("CHOICE ")) {
            String[] parts = message.split(" ");
            if (parts.length == 5 && Integer.parseInt(parts[1]) == myId) {
                String[] options = parts[4].split("\\|");
                int[] targets = new int[options.length];
                for (int i = 0; i < options.length; i++) {
                    targets[i] = Integer.parseInt(options[i]);
                }
                boardPanel.showChoices(targets);
            }
        }

        if (message.startsWith("TURN ")) {
            hideTrophyOffer();
            String[] parts = message.split(" ");
            int currentPlayerId = Integer.parseInt(parts[2]);
            boardPanel.focusPlayer(currentPlayerId);
            boardPanel.hideDie();
            boardPanel.setRollAvailable(currentPlayerId == myId);
        }

        if (message.startsWith("START ")) {
            gameStarted = true;
            boardPanel.clearGame();
            viewLayout.show(viewCards, "game");
            startButton.setVisible(false);
            readyButton.setEnabled(false);
            characterBox.setEnabled(false);
        }

        if (message.startsWith("END ")) {
            hideTrophyOffer();
            hideActionBar();
            hideMiniGame();
            hideEvent();
            stopRollAnimation();
            gameStarted = false;
            readyPlayers.clear();
            boardPanel.setRollAvailable(false);
            readyButton.setEnabled(false);
            characterBox.setEnabled(true);
            showEnding(message);
            return;
        }

        if (message.startsWith("STOP ")) {
            hideTrophyOffer();
            hideActionBar();
            hideMiniGame();
            hideEvent();
            stopRollAnimation();
            gameStarted = false;
            readyPlayers.clear();
            boardPanel.clearFocus();
            viewLayout.show(viewCards, "lobby");
            boardPanel.setRollAvailable(false);
            readyButton.setEnabled(characterBox.getSelectedIndex() > 0);
            characterBox.setEnabled(true);
            refreshLobby();
        }
    }


    private boolean takenByOther(int character) {
        if (character == 0) return false;

        for (Map.Entry<Integer, Integer> entry : chosenCharacters.entrySet()) {
            if (entry.getKey() != myId && entry.getValue() == character) return true;
        }
        return false;
    }

    private void sendChat() {
        String chat = chatField.getText().trim();

        if (!chat.isEmpty()) {
            send("CHAT " + chat);
            chatField.setText("");
        }
    }

    private void send(String message) {
        if (message.matches("^(ROLL|CHOOSE|BUY_TROPHY|EVENT_ACK|MINIGAME_READY|MINIGAME_SCORE|RPS_CHOICE)( .*)?$"))
            hideActionBar();
        if (out != null && socket != null && !socket.isClosed()) {
            try {
                out.writeUTF(message);
                out.flush();
            } catch (IOException e) {
                JOptionPane.showMessageDialog(this, "전송 오류: " + e.getMessage());
            }
        }
    }
}
