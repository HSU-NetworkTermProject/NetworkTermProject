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
import javax.swing.JSlider;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

public class GameClient extends JFrame {
    private final JTextField hostField = new JTextField("localhost", 12);
    private final JTextField portField = new JTextField("5000", 5);
    private final JTextField roomCodeField = new JTextField(3);
    private final JTextField nameField = new JTextField(10);
    private final JComboBox<String> characterBox = new JComboBox<>(Mascots.names());
    private final JButton createButton = new ActionButton("방 만들기");
    private final JButton joinButton = new ActionButton("방 참가하기");
    private final JButton readyButton = new ActionButton("준비하기", Theme.YELLOW, Theme.INK);
    private final JButton startButton = new ActionButton("게임 시작");
    private final JButton leaveButton = new ActionButton("방 나가기", Theme.BACKGROUND, Theme.INK);
    private final JTextArea messages = new JTextArea(18, 28);
    private final BoardGamePanel boardPanel = new BoardGamePanel();
    private final JLayeredPane gameArea = new JLayeredPane();
    private final JProgressBar actionBar = new JProgressBar(0, 1000);
    private final JTextField chatField = new JTextField(32);
    private final JButton chatButton = new ActionButton("보내기");
    private final CardLayout topLayout = new CardLayout();
    private final JPanel topCards = new JPanel(topLayout);
    private final CardLayout screenLayout = new CardLayout();
    private final JPanel screens = new JPanel(screenLayout);
    private final CardLayout viewLayout = new CardLayout();
    private final JPanel viewCards = new JPanel(viewLayout);
    private final JLabel lobbyTitle = LobbyPresentation.label("4인 대기실", Theme.TITLE);
    private final JPanel lobbyPlayers = new JPanel(new java.awt.GridLayout(4, 1, 0, 8));
    private final JLabel playerCount = LobbyPresentation.label("참가자 0 / 4", Theme.BOLD);
    private final JLabel roomLabel = LobbyPresentation.label("방 코드 확인 중", Theme.TITLE);
    private final JButton copyRoomButton = new ActionButton("코드 복사", Theme.BACKGROUND, Theme.INK);
    private final JLabel lobbyHint = LobbyPresentation.label("캐릭터를 선택하세요.", Theme.BOLD);
    private String interruptedGameNotice = "";
    private final JLabel turnLabel = LobbyPresentation.label("차례 확인 중", Theme.TITLE);
    private final JButton mapButton = new ActionButton("전체 맵");
    private boolean overviewOpen;
    private final JButton itemButton = new ActionButton("아이템");
    private final boolean[] inventory = new boolean[3];
    private javax.swing.JDialog itemDialog;
    private boolean shopOpen;
    private final String[] itemNames = {"주사위 눈 선택", "주사위 2배 이벤트", "트로피 위치 변경"};
    private final String[] itemDescriptions = {
        "1~6 중 선택한 값이 다음 주사위에 나옵니다.",
        "다음 주사위 결과의 2배만큼 이동합니다.",
        "현재 트로피를 다른 후보 칸으로 무작위 이동시킵니다."
    };
    private final JLabel entranceStatus = LobbyPresentation.label(" ", Theme.BODY);
    private String activeRoomCode = "";
    private final JLabel walletLabel = new JLabel("코인: - / 트로피: -");
    private final JLabel endingWinner = new JLabel("", JLabel.CENTER);
    private final JPanel endingRanks = new JPanel(new java.awt.GridLayout(0, 1, 0, 6));
    private final JPanel inGamePlayers = new JPanel(new java.awt.GridLayout(0, 1, 0, 4));
    private final Map<Integer, int[]> balances = new HashMap<>();
    private final BackgroundMusic music = new BackgroundMusic();

    private Socket socket;
    private DataOutputStream out;
    private final java.util.concurrent.ExecutorService sender =
        java.util.concurrent.Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "server-writer");
            thread.setDaemon(true);
            return thread;
        });
    private int myId;
    private int lastCharacterChoice;
    private int confirmedCharacter;
    private int hostId;
    private boolean gameStarted;
    private NetworkMiniGamePanel miniGamePanel;
    private EventCardPanel eventPanel;
    private boolean trophyCelebrating;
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
        Mascots.preload();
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
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setLayout(new BorderLayout());

        Thread musicShutdown = new Thread(music::closeOnShutdown, "close-campus-bgm");
        Runtime.getRuntime().addShutdownHook(musicShutdown);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosing(java.awt.event.WindowEvent event) {
                if (!warnIfGameInProgress()) dispose();
            }

            @Override public void windowClosed(java.awt.event.WindowEvent event) {
                leavingRoom = true;
                if (socket != null) {
                    try {
                        socket.close();
                    } catch (IOException error) {
                        System.err.println("소켓 종료 오류: " + error.getMessage());
                    }
                }
                hideMiniGame();
                hideActionBar();
                music.close();
                sender.shutdown();
                Runtime.getRuntime().removeShutdownHook(musicShutdown);
            }
        });
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(Theme.PAPER);
        header.setBorder(Theme.padding(10, 24, 10, 24));
        header.add(LobbyPresentation.label("CAMPUS DASH  |  공강파티", Theme.TITLE), BorderLayout.WEST);
        javax.swing.JToggleButton musicToggle = new javax.swing.JToggleButton("음악 끄기", true);
        musicToggle.setFont(Theme.BOLD);
        musicToggle.addActionListener(event -> {
            boolean enabled = musicToggle.isSelected();
            musicToggle.setText(enabled ? "음악 끄기" : "음악 켜기");
            music.setEnabled(enabled);
        });
        JSlider musicVolume = new JSlider(0, 100, 70);
        musicVolume.setPreferredSize(new Dimension(110, 28));
        musicVolume.setToolTipText("배경음 볼륨");
        musicVolume.addChangeListener(event -> music.setVolume(musicVolume.getValue()));
        JPanel musicControls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        musicControls.setOpaque(false);
        musicControls.add(LobbyPresentation.label("볼륨", Theme.SMALL));
        musicControls.add(musicVolume);
        musicControls.add(musicToggle);
        header.add(musicControls, BorderLayout.EAST);

        JPanel lobby = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 4));
        lobby.setBackground(Theme.CREAM);
        lobby.add(roomLabel);
        lobby.add(copyRoomButton);
        copyRoomButton.setEnabled(false);
        copyRoomButton.addActionListener(event -> {
            try {
                java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(
                    new java.awt.datatransfer.StringSelection(activeRoomCode), null);
                copyRoomButton.setText("복사 완료");
            } catch (IllegalStateException busy) {
                copyRoomButton.setText("다시 복사");
            }
        });
        lobby.add(new JLabel("캐릭터"));
        lobby.add(characterBox);
        lobby.add(readyButton);
        lobby.add(startButton);
        lobby.add(leaveButton);
        lobby.add(walletLabel);

        topCards.add(new JPanel(), "entrance");
        topCards.setVisible(false);
        topCards.add(lobby, "lobby");
        JPanel north = new JPanel(new BorderLayout());
        north.add(header, BorderLayout.NORTH);
        north.add(topCards, BorderLayout.CENTER);
        add(north, BorderLayout.NORTH);

        messages.setEditable(false);
        messages.setFont(Theme.BODY);
        messages.setLineWrap(true);
        messages.setWrapStyleWord(true);
        JPanel lobbyView = LobbyPresentation.background();
        lobbyView.add(lobbyTitle, BorderLayout.NORTH);
        lobbyView.add(lobbyHint, BorderLayout.SOUTH);
        JPanel roster = LobbyPresentation.card(new BorderLayout(0, 10));
        lobbyPlayers.setOpaque(false);
        roster.add(playerCount, BorderLayout.NORTH);
        JScrollPane rosterScroll = new JScrollPane(lobbyPlayers);
        rosterScroll.setBorder(null);
        rosterScroll.setOpaque(false);
        rosterScroll.getViewport().setOpaque(false);
        rosterScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        rosterScroll.getVerticalScrollBar().setUnitIncrement(16);
        roster.add(rosterScroll, BorderLayout.CENTER);
        roster.setPreferredSize(new Dimension(310, 300));
        lobbyView.add(roster, BorderLayout.WEST);
        lobbyView.add(LobbyPresentation.preview(), BorderLayout.CENTER);
        viewCards.add(lobbyView, "lobby");
        JPanel endingView = LobbyPresentation.background();
        JPanel endingHeader = new JPanel(new java.awt.GridLayout(2, 1, 0, 12));
        endingHeader.setOpaque(false);
        JLabel endingTitle = LobbyPresentation.label("최종 순위", Theme.DISPLAY);
        endingTitle.setHorizontalAlignment(JLabel.CENTER);
        endingWinner.setFont(Theme.TITLE);
        endingWinner.setForeground(Theme.INK);
        endingHeader.add(endingTitle);
        endingHeader.add(endingWinner);
        endingRanks.setBackground(Theme.PAPER);
        endingRanks.setBorder(Theme.padding(12, 18, 12, 18));
        JButton endingBack = new ActionButton("대기실로 돌아가기");
        endingBack.addActionListener(event -> {
            viewLayout.show(viewCards, "lobby");
            readyButton.setEnabled(characterBox.getSelectedIndex() > 0);
            refreshLobby();
        });
        endingView.add(endingHeader, BorderLayout.NORTH);
        JPanel rankingCard = LobbyPresentation.card(new BorderLayout());
        JScrollPane rankingScroll = new JScrollPane(endingRanks);
        rankingScroll.setBorder(null);
        rankingCard.add(rankingScroll, BorderLayout.CENTER);
        endingView.add(rankingCard, BorderLayout.CENTER);
        endingView.add(endingBack, BorderLayout.SOUTH);
        viewCards.add(endingView, "ending");
        gameArea.setPreferredSize(new Dimension(680, 680));
        boardPanel.setBackground(Theme.BACKGROUND);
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
                    layoutEventCard();
                }
                if (trophyPanel != null && trophyPanel.getParent() == gameArea)
                    trophyPanel.setBounds((gameArea.getWidth() - 440) / 2,
                        (gameArea.getHeight() - 180) / 2, 440, 180);
            }
        });
        JPanel gameView = new JPanel(new BorderLayout());
        turnLabel.setHorizontalAlignment(JLabel.CENTER);
        turnLabel.putClientProperty("html.disable", true);
        turnLabel.setBorder(Theme.padding(5, 8, 5, 8));
        JPanel gameHeader = new JPanel(new BorderLayout());
        gameHeader.add(turnLabel, BorderLayout.CENTER);
        gameHeader.add(mapButton, BorderLayout.EAST);
        gameHeader.add(itemButton, BorderLayout.WEST);
        itemButton.setEnabled(false);
        itemButton.addActionListener(e -> openItems(false));
        mapButton.addActionListener(e -> setOverview(!overviewOpen));
        gameView.add(gameHeader, BorderLayout.NORTH);
        gameView.add(gameArea, BorderLayout.CENTER);
        viewCards.add(gameView, "game");
        JPanel chat = LobbyPresentation.card(new BorderLayout(0, 8));
        chat.setPreferredSize(new Dimension(275, 0));
        JPanel chatHeader = new JPanel(new BorderLayout(0, 8));
        chatHeader.setOpaque(false);
        inGamePlayers.setOpaque(false);
        chatHeader.add(inGamePlayers, BorderLayout.CENTER);
        chatHeader.add(LobbyPresentation.label("방 채팅", Theme.BOLD), BorderLayout.SOUTH);
        chat.add(chatHeader, BorderLayout.NORTH);
        chat.add(new JScrollPane(messages), BorderLayout.CENTER);
        JPanel chatInput = new JPanel(new BorderLayout(6, 0));
        chatInput.setOpaque(false);
        chatInput.add(chatField, BorderLayout.CENTER);
        chatInput.add(chatButton, BorderLayout.EAST);
        chat.add(chatInput, BorderLayout.SOUTH);
        JPanel connectedView = new JPanel(new BorderLayout());
        connectedView.setBackground(Theme.BACKGROUND);
        connectedView.add(viewCards, BorderLayout.CENTER);
        connectedView.add(chat, BorderLayout.EAST);

        JPanel entrance = LobbyPresentation.background();
        entrance.add(LobbyPresentation.preview(), BorderLayout.CENTER);
        JPanel form = LobbyPresentation.card(new java.awt.GridBagLayout());
        java.awt.GridBagConstraints field = new java.awt.GridBagConstraints();
        field.gridx = 0;
        field.gridy = 0;
        field.weightx = 1;
        field.fill = java.awt.GridBagConstraints.HORIZONTAL;
        field.insets = new java.awt.Insets(4, 4, 4, 4);
        form.add(LobbyPresentation.label("메인 로비", Theme.TITLE), field);
        String[] captions = {"플레이어 이름", "서버 주소", "포트"};
        JTextField[] inputs = {nameField, hostField, portField};
        JPanel advanced = new JPanel(new java.awt.GridLayout(0, 1, 0, 4));
        advanced.setOpaque(false);
        for (int i = 0; i < inputs.length; i++) {
            JLabel caption = LobbyPresentation.label(captions[i], Theme.BOLD);
            caption.setLabelFor(inputs[i]);
            if (i == 0) {
                field.gridy++;
                form.add(caption, field);
                field.gridy++;
                form.add(inputs[i], field);
            } else {
                advanced.add(caption);
                advanced.add(inputs[i]);
            }
        }
        field.gridy++;
        form.add(createButton, field);
        field.gridy++;
        JLabel codeCaption = LobbyPresentation.label("3자리 방 코드", Theme.BOLD);
        codeCaption.setLabelFor(roomCodeField);
        JPanel joinFields = new JPanel(new java.awt.GridLayout(0, 1, 0, 4));
        joinFields.setOpaque(false);
        joinFields.add(codeCaption);
        joinFields.add(roomCodeField);
        joinFields.setVisible(false);
        form.add(joinFields, field);
        field.gridy++;
        form.add(joinButton, field);
        joinButton.addActionListener(event -> {
            if (joinFields.isVisible()) {
                connect(false);
            } else {
                joinFields.setVisible(true);
                form.revalidate();
                roomCodeField.requestFocusInWindow();
            }
        });
        roomCodeField.addActionListener(event -> {
            if (joinButton.isEnabled()) connect(false);
        });
        field.gridy++;
        entranceStatus.setForeground(Theme.RED.darker());
        form.add(entranceStatus, field);
        field.gridy++;
        javax.swing.JToggleButton advancedToggle = new javax.swing.JToggleButton("고급 설정");
        advanced.setVisible(false);
        advancedToggle.addActionListener(event -> {
            advanced.setVisible(advancedToggle.isSelected());
            form.revalidate();
        });
        form.add(advancedToggle, field);
        field.gridy++;
        form.add(advanced, field);
        form.setPreferredSize(new Dimension(300, 375));
        entrance.add(form, BorderLayout.EAST);
        screens.add(entrance, "entrance");
        screens.add(connectedView, "connected");
        add(screens, BorderLayout.CENTER);

        readyButton.setEnabled(false);
        startButton.setVisible(false);
        boardPanel.setRollAction(() -> send("ROLL"));
        boardPanel.setChoiceAction(target -> send("CHOOSE " + target));
        chatButton.setEnabled(false);

        createButton.addActionListener(e -> connect(true));
        characterBox.setRenderer((list, value, index, selected, focused) -> {
            JLabel label = (JLabel) new DefaultListCellRenderer()
                .getListCellRendererComponent(list, value, index, selected, focused);
            int character = index < 0 ? characterBox.getSelectedIndex() : index;
            label.setIcon(Mascots.icon(character, 28));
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

        Dimension available = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
            .getMaximumWindowBounds().getSize();
        // 한 모니터에서 4개 클라이언트를 배치할 수 있도록 분할 화면 기준 크기를 사용한다.
        setMinimumSize(new Dimension(Math.min(720, available.width), Math.min(480, available.height)));
        setSize(Math.min(960, available.width), Math.min(540, available.height));
        setLocationRelativeTo(null);
    }

    private void setOverview(boolean open) {
        overviewOpen = open;
        boardPanel.setOverview(open, myId);
        gameArea.setLayer(boardPanel, open ? JLayeredPane.POPUP_LAYER + 1 : JLayeredPane.DEFAULT_LAYER);
        mapButton.setText(open ? "턴 화면으로" : "전체 맵");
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
            entranceStatus.setText("고급 설정에서 포트를 확인하세요.");
            return;
        }

        String error = name.isEmpty() || name.matches(".*\\s.*") ? "공백 없는 이름을 입력하세요."
            : host.isEmpty() ? "고급 설정에서 서버 주소를 입력하세요."
            : !createRoom && !roomCode.matches("[1-9]\\d{2}") ? "3자리 방 코드를 확인하세요." : null;
        if (error != null) {
            entranceStatus.setText(error);
            return;
        }

        entranceStatus.setText(" ");
        createButton.setEnabled(false);
        joinButton.setEnabled(false);
        leavingRoom = false;
        new Thread(() -> receive(host, port, roomCode, name, createRoom), "server-reader").start();
    }

    private void receive(String host, int port, String roomCode, String name, boolean createRoom) {
        try (Socket connection = openConnection(host, port);
             DataInputStream in = new DataInputStream(connection.getInputStream());
             DataOutputStream writer = new DataOutputStream(connection.getOutputStream())) {
            writer.writeUTF(createRoom ? "CREATE_ROOM" : "JOINROOM " + roomCode);
            writer.flush();

            String welcome = in.readUTF();
            if (!welcome.startsWith("WELCOME ")) {
                String reason = switch (welcome) {
                    case "ERROR INVALID_ROOM" -> "일치하는 방이 없습니다. 방 코드를 확인하세요.";
                    case "ERROR ROOM_FULL" -> "참가 인원이 가득 찼거나 이미 게임 중인 방입니다.";
                    case "ERROR ROOM_EXISTS" -> "서버에 이미 방이 있습니다. 방 코드로 참가하세요.";
                    default -> "입장하지 못했습니다. 방 상태를 확인하세요.";
                };
                SwingUtilities.invokeLater(() -> entranceStatus.setText(reason));
                return;
            }

            writer.writeUTF("NAME " + name);
            writer.flush();
            SwingUtilities.invokeLater(() -> {
                socket = connection;
                out = writer;
                readyButton.setEnabled(false);
                chatButton.setEnabled(true);
                hostField.setEnabled(false);
                portField.setEnabled(false);
                roomCodeField.setEnabled(false);
                nameField.setEnabled(false);
                updateRoomCode(createRoom ? "" : roomCode);
                topLayout.show(topCards, "lobby");
                topCards.setVisible(true);
                screenLayout.show(screens, "connected");
                messages.setText("");
                showMessage(welcome);
            });

            while (true) {
                String message = in.readUTF();
                SwingUtilities.invokeLater(() -> showMessage(message));
            }
        } catch (IOException e) {
            SwingUtilities.invokeLater(() -> {
                if (isDisplayable() && !leavingRoom)
                    entranceStatus.setText("연결이 끊겼습니다. 서버 설정을 확인하세요.");
            });
        } finally {
            SwingUtilities.invokeLater(() -> {
                socket = null;
                out = null;
                myId = 0;
                hostId = 0;
                gameStarted = false;
                hideMiniGame();
                hideEvent();
                hideTrophyOffer();
                hideActionBar();
                topLayout.show(topCards, "entrance");
                topCards.setVisible(false);
                screenLayout.show(screens, "entrance");
                viewLayout.show(viewCards, "lobby");

                lastCharacterChoice = 0;
                interruptedGameNotice = "";
                confirmedCharacter = 0;
                chosenCharacters.clear();
                playerNames.clear();
                joinedPlayers.clear();
                readyPlayers.clear();
                balances.clear();
                inGamePlayers.removeAll();
                lobbyPlayers.removeAll();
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

    private static Socket openConnection(String host, int port) throws IOException {
        Socket connection = new Socket();
        try {
            connection.connect(new java.net.InetSocketAddress(host, port), 5000);
            return connection;
        } catch (IOException error) {
            connection.close();
            throw error;
        }
    }

    private void leaveRoom() {
        if (socket == null || warnIfGameInProgress()) return;
        leavingRoom = true;
        leaveButton.setEnabled(false);

        try {
            socket.close();
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "방 나가기 오류: " + e.getMessage());
        }
    }

    private boolean warnIfGameInProgress() {
        if (!gameStarted) return false;
        JOptionPane.showMessageDialog(this,
            "4인 게임이 진행 중이라 방을 나갈 수 없습니다. 게임이 끝날 때까지 기다려 주세요.",
            "게임 진행 중", JOptionPane.WARNING_MESSAGE);
        return true;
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
        if ((rolling || trophyCelebrating) && isGameProgress(message)) {
            pendingGameMessages.add(message);
        } else {
            updateGame(message);
            if (message.startsWith("MOVE ") && boardPanel.isMoving()) {
                rolling = true;
                drainGameMessages(320);
            }
        }

    }

    private static boolean isGameProgress(String message) {
        return message.startsWith("ROLL ") || message.startsWith("MOVE ") || message.startsWith("CHOICE ")
            || message.startsWith("TURN ") || message.startsWith("TROPHY ")
            || message.equals("TROPHY_OFFER_CLOSED") || message.startsWith("TROPHY_OFFER ") || message.startsWith("TROPHY_COLLECT ")
            || message.startsWith("STATUS ")
            || message.startsWith("MINIGAME ") || message.startsWith("MINIGAME_")
            || message.startsWith("RPS_") || message.startsWith("EVENT ")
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
        music.setPaused(false);
        if (miniGamePanel == null) return;
        miniGamePanel.stopGame();
        gameArea.remove(miniGamePanel);
        miniGamePanel = null;
        boardPanel.setCovered(false);
        gameArea.repaint();
    }

    private void hideEvent() {
        if (eventPanel == null) return;
        gameArea.remove(eventPanel);
        eventPanel = null;
        gameArea.repaint();
    }

    private void layoutEventCard() {
        int width = Math.min(eventPanel.getPreferredSize().width, Math.max(0, gameArea.getWidth() - 24));
        int height = Math.min(eventPanel.getPreferredSize().height, Math.max(0, gameArea.getHeight() - 24));
        eventPanel.setBounds((gameArea.getWidth() - width) / 2,
            (gameArea.getHeight() - height) / 2, width, height);
        eventPanel.validate();
        eventPanel.repaint();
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
        endingRanks.removeAll();
        for (String entry : entries) {
            String[] fields = entry.split(":");
            int id = Integer.parseInt(fields[0]);
            int rank = Integer.parseInt(fields[3]);
            String name = playerNames.getOrDefault(id, id + "번 플레이어");
            if (rank == 1) {
                winners.add(name);
                winnerCount++;
            }
            endingRanks.add(LobbyPresentation.mascotLine(rank + "위  " + name
                + "    트로피 " + fields[1] + "개    코인 " + fields[2] + "개",
                chosenCharacters.getOrDefault(id, 0), 58));
        }
        endingWinner.setText((winnerCount > 1 ? "공동 우승: " : "우승: ")
            + winners);
        endingRanks.revalidate();
        endingRanks.repaint();
        viewLayout.show(viewCards, "ending");
    }

    private void animateRoll(int playerId, int result) {
        if (moveTimer != null) moveTimer.stop();
        rolling = true;
        boardPanel.setRollAvailable(false);
        boardPanel.rollDie(result, 0);
        final int[] frame = {0};
        rollTimer = new Timer(33, event -> {
            if (++frame[0] < 42) {
                boardPanel.rollDie(result, frame[0] / 42.0);
                return;
            }
            rollTimer.stop();
            boardPanel.revealRoll(playerId, result);
            holdTimer = new Timer(650, done -> drainGameMessages(0));
            holdTimer.setRepeats(false);
            holdTimer.start();
        });
        rollTimer.start();
    }

    private void drainGameMessages(int initialDelay) {
        moveTimer = new Timer(320, event -> {
            if (boardPanel.isMoving() || trophyCelebrating) return;
            if (pendingGameMessages.isEmpty()) {
                ((Timer) event.getSource()).stop();
                rolling = false;
                return;
            }
            while (!pendingGameMessages.isEmpty()) {
                String next = pendingGameMessages.remove();
                updateGame(next);
                if (next.startsWith("MOVE ") || next.startsWith("ROLL ") || !rolling
                        || trophyCelebrating) break;
            }
        });
        moveTimer.setInitialDelay(initialDelay);
        moveTimer.start();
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
                boardPanel.setCharacter(playerId, character);
                if (playerId == myId) confirmedCharacter = character;
                characterBox.repaint();
            }
        }

        if (message.startsWith("LEAVE ")) {
            int playerId = Integer.parseInt(message.substring(6));
            if (gameStarted && interruptedGameNotice.isEmpty()) {
                String name = playerNames.getOrDefault(playerId, playerId + "번 플레이어");
                interruptedGameNotice = name + "님이 나가 게임이 중단되었습니다. ";
            }
            chosenCharacters.remove(playerId);
            playerNames.remove(playerId);
            joinedPlayers.remove(playerId);
            readyPlayers.remove(playerId);
            balances.remove(playerId);
            boardPanel.removePlayer(playerId);
            characterBox.repaint();
        }

        if (message.startsWith("ROOM ")) {
            roomCodeField.setText(message.substring(5));
            updateRoomCode(message.substring(5));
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

    private void refreshPlayerInfo() {
        inGamePlayers.removeAll();
        if (gameStarted) {
            for (int id : joinedPlayers.stream().sorted().toList()) {
                int[] balance = balances.get(id);
                JPanel card = LobbyPresentation.card(new BorderLayout(0, 2));
                card.setBorder(Theme.padding(4, 8, 4, 8));
                card.add(LobbyPresentation.mascotLine(
                    playerNames.getOrDefault(id, id + "번 플레이어") + (id == myId ? " (나)" : ""),
                    chosenCharacters.getOrDefault(id, 0), 24), BorderLayout.CENTER);
                card.add(LobbyPresentation.balanceLine(balance), BorderLayout.SOUTH);
                inGamePlayers.add(card);
            }
        }
        inGamePlayers.revalidate();
        inGamePlayers.repaint();
    }

    private void updateRoomCode(String code) {
        activeRoomCode = code;
        roomLabel.setText(code.isEmpty() ? "방 코드 발급 중" : "방 코드 " + code);
        copyRoomButton.setEnabled(!code.isEmpty());
        copyRoomButton.setText("코드 복사");
    }

    private void refreshLobby() {
        refreshPlayerCards();
        readyButton.setText(readyPlayers.contains(myId) ? "준비 완료" : "준비하기");
        boolean host = myId != 0 && myId == hostId;
        startButton.setVisible(host && !gameStarted);
        startButton.setEnabled(host && !gameStarted && joinedPlayers.size() == 4
            && readyPlayers.containsAll(joinedPlayers));
        lobbyHint.setText(interruptedGameNotice + (!readyPlayers.contains(myId)
            ? (confirmedCharacter == 0 ? "캐릭터를 선택하세요." : "준비하기를 눌러 주세요.")
            : joinedPlayers.size() < 4 ? "참가자 4명이 모이면 게임을 시작할 수 있어요."
            : !readyPlayers.containsAll(joinedPlayers) ? "다른 참가자가 준비 중이에요."
            : host ? "모두 준비됐어요. 게임을 시작하세요." : "방장이 게임을 시작할 때까지 기다려 주세요."));
    }

    private void refreshPlayerCards() {
        lobbyPlayers.removeAll();
        playerCount.setText("참가 " + joinedPlayers.size() + " / 4  ·  준비 완료 "
            + joinedPlayers.stream().filter(readyPlayers::contains).count() + " / 4");
        for (int id = 1; id <= 4; id++) {
            String name = joinedPlayers.contains(id) ? playerNames.getOrDefault(id, "이름 확인 중") : null;
            lobbyPlayers.add(LobbyPresentation.playerCard(id, name, chosenCharacters.getOrDefault(id, 0),
                id == hostId, readyPlayers.contains(id), id == myId));
        }
        lobbyPlayers.revalidate();
        lobbyPlayers.repaint();
    }

    // 턴 안내와 게임 종료 메시지에 따라 조작 가능 여부를 바꾼다.
    private void openItems(boolean shop) {
        if (itemDialog != null) itemDialog.dispose();
        shopOpen = shop;
        itemDialog = new javax.swing.JDialog(this, shop ? "캠퍼스 상점" : "보유 아이템", false);
        JPanel panel = LobbyPresentation.card(new java.awt.GridLayout(0, 1, 8, 8));
        if (shop) panel.add(new JLabel(walletLabel.getText()));
        int[] prices = {30, 50, 100};
        for (int i = 0; i < 3; i++) {
            final int item = i;
            JButton action = new ActionButton(itemNames[i] + (shop ? " · " + prices[i] + "코인"
                : inventory[i] ? " · 보유중 · 사용하기" : " · 미보유중"));
            action.setEnabled(shop ? !inventory[i] : inventory[i] && itemButton.isEnabled());
            action.addActionListener(e -> {
                if (shop) {
                    if (JOptionPane.showConfirmDialog(itemDialog,
                            itemNames[item] + "\n" + itemDescriptions[item] + "\n"
                            + prices[item] + "코인으로 구매할까요? (종류별 최대 1개)",
                            "구매 확인", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION)
                        send("BUY_ITEM " + item);
                    return;
                }
                int face = 0;
                if (item == 0) {
                    Object selected = JOptionPane.showInputDialog(itemDialog, "원하는 눈을 선택하세요.",
                        "주사위 눈", JOptionPane.QUESTION_MESSAGE, null, new Integer[]{1,2,3,4,5,6}, 1);
                    if (selected == null) return;
                    face = (Integer) selected;
                }
                if (JOptionPane.showConfirmDialog(itemDialog, itemNames[item] + "\n"
                        + itemDescriptions[item] + (item == 0 ? "\n선택한 눈: " + face : "")
                        + "\n이번 턴의 아이템 사용 기회를 소모합니다. 사용할까요?",
                        "아이템 사용", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
                    send("USE_ITEM " + item + " " + face);
                    itemDialog.dispose();
                }
            });
            panel.add(action);
        }
        JButton close = new ActionButton("닫기");
        close.addActionListener(e -> { if (shop) send("CLOSE_SHOP"); itemDialog.dispose(); });
        panel.add(close);
        itemDialog.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosing(java.awt.event.WindowEvent e) { if (shop) send("CLOSE_SHOP"); }
        });
        itemDialog.setContentPane(panel);
        itemDialog.setSize(370, 300);
        itemDialog.setLocationRelativeTo(this);
        itemDialog.setVisible(true);
    }

    private void updateGame(String message) {
        if (message.startsWith("INVENTORY ")) {
            String[] parts = message.split(" ");
            for (int i = 0; i < 3; i++) inventory[i] = Boolean.parseBoolean(parts[i + 2]);
            if (shopOpen && itemDialog != null && itemDialog.isVisible()) openItems(true);
        }
        if (message.equals("SHOP_OPEN")) openItems(true);
        if (message.equals("SHOP_CLOSE") || message.startsWith("TURN ")
                || message.startsWith("MINIGAME ") || message.startsWith("END ")
                || message.startsWith("STOP ") || message.startsWith("ROLL ")) {
            shopOpen = false;
            if (itemDialog != null) itemDialog.dispose();
            itemButton.setEnabled(false);
        }
        if (message.startsWith("TURN ")) itemButton.setEnabled(Integer.parseInt(message.split(" ")[2]) == myId);
        if (message.startsWith("ITEM_USED ")) itemButton.setEnabled(false);
        if (message.startsWith("DICE_MULTIPLIER "))
            boardPanel.setDieMultiplier(Integer.parseInt(message.substring(16)));
        if (message.startsWith("ACTION_TIMER ")) showActionTimer(message);
        if (message.startsWith("EVENT ")) {
            setOverview(false);
            String[] parts = message.split(" ");
            int playerId = Integer.parseInt(parts[1]);
            EventDeck.Card card = events == null ? null : events.get(Integer.parseInt(parts[2]));
            if (card == null) card = new EventDeck.Card(Integer.parseInt(parts[2]),
                "이벤트", "이벤트 카드를 확인하세요.", "", 0);
            hideEvent();
            boardPanel.setRollAvailable(false);
            String eventPlayer = playerNames.getOrDefault(playerId, playerId + "번 플레이어");
            eventPanel = new EventCardPanel(card, eventPlayer,
                playerId == myId, () -> send("EVENT_ACK"));
            gameArea.add(eventPanel, JLayeredPane.POPUP_LAYER);
            layoutEventCard();
            gameArea.repaint();
            messages.append("[이벤트] " + eventPlayer + " · " + card.title()
                + " · " + card.description() + "\n");
            messages.setCaretPosition(messages.getDocument().getLength());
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
            animateRoll(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
        }
        if (message.startsWith("MINIGAME ")) {
            setOverview(false);
            hideTrophyOffer();
            String[] parts = message.split(" ");
            hideMiniGame();
            music.setPaused("5".equals(parts[2]));
            boardPanel.setCovered(true);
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
            java.util.List<String[]> sortedEntries = new java.util.ArrayList<>();
            for (int i = 3; i < parts.length; i++) sortedEntries.add(parts[i].split(":"));
            sortedEntries.sort(java.util.Comparator.comparingInt(entry -> Integer.parseInt(entry[2])));
            java.util.List<JLabel> results = new java.util.ArrayList<>();
            for (String[] entry : sortedEntries) {
                int id = Integer.parseInt(entry[0]);
                int score = Integer.parseInt(entry[1]);
                String result = playerNames.getOrDefault(id, id + "번 플레이어")
                    + (gameId == 2 ? "" : ": " + score
                        + (gameId == 1 ? "ms" : gameId == 3 ? "회" : gameId == 4 ? "회 시도"
                            : gameId == 5 ? "/8 성공" : ""))
                    + " / " + entry[2] + "위 +" + entry[3] + "코인";
                results.add(LobbyPresentation.mascotLine(result, chosenCharacters.getOrDefault(id, 0), 36));
            }
            miniGamePanel.showResults(names[gameId] + " 결과", results);
        }
        if (message.startsWith("STATUS ")) {
            String[] parts = message.split(" ");
            if (parts.length == 4) {
                int id = Integer.parseInt(parts[1]);
                int[] next = {Integer.parseInt(parts[2]), Integer.parseInt(parts[3])};
                int[] previous = balances.put(id, next);
                if (previous != null && (next[0] > previous[0] || next[1] > previous[1]))
                    boardPanel.celebrate(id);
                if (id == myId) walletLabel.setText("코인: " + next[0] + " / 트로피: " + next[1]);
                refreshPlayerInfo();
            }
        }

        if (message.equals("TROPHY_OFFER_CLOSED")) {
            hideTrophyOffer();
            hideActionBar();
        }

        if (message.startsWith("TROPHY_OFFER ")) {
            setOverview(false);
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
            if (parts.length == 3) {
                int playerId = Integer.parseInt(parts[1]);
                if (playerId == myId) boardPanel.clearChoices();
                boardPanel.setPlayerTile(playerId, Integer.parseInt(parts[2]));
            }
        }

        if (message.startsWith("TROPHY_COLLECT ")) {
            int player = Integer.parseInt(message.split(" ")[1]);
            TrophyEvent.Mascot mascot = switch (chosenCharacters.getOrDefault(player, 0)) {
                case 1 -> TrophyEvent.Mascot.GREEN;
                case 2 -> TrophyEvent.Mascot.CAT;
                case 4 -> TrophyEvent.Mascot.DUO;
                default -> TrophyEvent.Mascot.BOOGI;
            };
            trophyCelebrating = true;
            boolean alreadyDraining = rolling;
            TrophyEvent.playMascot(this, playerNames.getOrDefault(player, player + "번 플레이어"),
                mascot, () -> {
                    trophyCelebrating = false;
                    if (!alreadyDraining && !pendingGameMessages.isEmpty()) {
                        rolling = true;
                        drainGameMessages(0);
                    }
                });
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
            String player = playerNames.getOrDefault(currentPlayerId, currentPlayerId + "번 플레이어");
            turnLabel.setText("라운드 " + parts[1] + " / 10  ·  "
                + (currentPlayerId == myId ? "내 차례" : player + " 차례"));
            boardPanel.focusPlayer(currentPlayerId);
            boardPanel.hideDie();
            boardPanel.setRollAvailable(currentPlayerId == myId);
        }

        if (message.startsWith("START ")) {
            setOverview(false);
            interruptedGameNotice = "";
            gameStarted = true;
            turnLabel.setText("차례 확인 중");
            balances.clear();
            boardPanel.clearGame();
            chosenCharacters.forEach(boardPanel::setCharacter);
            refreshPlayerInfo();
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
            boardPanel.setCovered(true);
            refreshPlayerInfo();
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
            boardPanel.setCovered(true);
            refreshPlayerInfo();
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
            DataOutputStream writer = out;
            Socket connection = socket;
            sender.execute(() -> {
                try {
                    writer.writeUTF(message);
                    writer.flush();
                } catch (IOException e) {
                    SwingUtilities.invokeLater(() -> {
                        if (socket == connection && !leavingRoom)
                            JOptionPane.showMessageDialog(this, "전송 오류: " + e.getMessage());
                    });
                }
            });
        }
    }
}
