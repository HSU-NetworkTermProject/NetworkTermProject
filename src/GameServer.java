import java.awt.BorderLayout;
import java.awt.GraphicsEnvironment;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Vector;
import java.util.Arrays;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

public class GameServer {
    private static final int PORT = 5000;
    private static final int MAX_PLAYERS = 4;
    private static final int STARTING_COINS = 50;
    private static final int TROPHY_PRICE = 100;
    private static final int RESPONSE_SECONDS = Math.max(1,
        Integer.getInteger("game.responseSeconds", 10));

    private String roomCode;
    // 교재의 UserVec처럼 현재 접속한 클라이언트 서비스 스레드를 보관한다.
    private final Vector<Player> players = new Vector<>();
    private final SecureRandom random = new SecureRandom();

    private JTextArea logArea;
    private boolean started;
    private int turn;
    private int round;
    private int miniGameId;
    private final java.util.Map<Integer, Integer> miniScores = new java.util.HashMap<>();
    private final ScheduledExecutorService miniClock = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "minigame-clock");
        thread.setDaemon(true);
        return thread;
    });
    private final java.util.List<Integer> keyFinishOrder = new java.util.ArrayList<>();
    private final java.util.Set<Integer> miniReady = new java.util.HashSet<>();
    private final int[] rpsBracket = new int[MAX_PLAYERS];
    private final java.util.Map<Integer, Integer> rpsChoices = new java.util.HashMap<>();
    private final int[] rpsPlacements = new int[MAX_PLAYERS];
    private int rpsMatch;
    private long miniStartNanos;
    private BoardRouteMap board;
    private TrophyManager trophies;
    private EventDeck events;
    private long eventSequence;

    private void responseTimer(Player player, String action, int seconds, Runnable fallback) {
        long token = ++player.responseToken;
        long now = System.currentTimeMillis();
        broadcast("ACTION_TIMER " + action + " " + player.id + " " + seconds + " "
            + (now + seconds * 1000L) + " " + now);
        miniClock.schedule(() -> {
            synchronized (GameServer.this) {
                if (started && players.contains(player) && player.responseToken == token) fallback.run();
            }
        }, seconds, TimeUnit.SECONDS);
    }
    private Player hostPlayer;

    public static void main(String[] args) throws IOException {
        if (GraphicsEnvironment.isHeadless() || (args.length > 0 && "--console".equals(args[0]))) {
            new GameServer().run(PORT);
        } else {
            SwingUtilities.invokeLater(() -> new GameServer().showGui());
        }
    }

    private void showGui() {
        JFrame frame = new JFrame("공강파티 서버");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        logArea = new JTextArea(18, 48);
        logArea.setEditable(false);

        JTextField portField = new JTextField(Integer.toString(PORT), 7);
        JButton startButton = new JButton("서버 시작");
        JPanel controls = new JPanel();
        controls.add(portField);
        controls.add(startButton);

        startButton.addActionListener(event -> {
            try {
                int port = Integer.parseInt(portField.getText().trim());
                if (port < 1 || port > 65535) throw new NumberFormatException();
                run(port);
                portField.setEnabled(false);
                startButton.setEnabled(false);
            } catch (NumberFormatException e) {
                log("포트는 1~65535 사이의 숫자로 입력하세요.");
            } catch (IOException e) {
                log("서버 시작 실패: " + e.getMessage());
            }
        });

        frame.add(new JScrollPane(logArea), BorderLayout.CENTER);
        frame.add(controls, BorderLayout.SOUTH);
        frame.pack();
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
    }

    private void run(int port) throws IOException {
        try {
            board = new BoardRouteMap(Path.of("assets/board/board_tiles_measured.csv"));
            trophies = new TrophyManager(Path.of("assets/board/board_tiles_preset.csv"), random);
            events = new EventDeck(Path.of("assets/board/event_cards.csv"),
                Path.of("assets/board/board_tiles_preset.csv"));
        } catch (Exception e) {
            throw new IOException("보드 설정을 읽지 못했습니다: " + e.getMessage(), e);
        }
        ServerSocket server = new ServerSocket(port);
        log("서버 대기 중: " + port);
        new AcceptServer(server).start();
    }

    private void log(String message) {
        System.out.println(message);
        if (logArea != null) {
            SwingUtilities.invokeLater(() -> {
                logArea.append(message + "\n");
                logArea.setCaretPosition(logArea.getDocument().getLength());
            });
        }
    }

    // 접속 수락은 별도 스레드에서 계속 수행하고, 접속마다 서비스 스레드를 만든다.
    private class AcceptServer extends Thread {
        private final ServerSocket server;

        AcceptServer(ServerSocket server) {
            super("accept-server");
            this.server = server;
        }

        @Override
        public void run() {
            try (ServerSocket listeningSocket = server) {
                while (true) {
                    Socket socket = listeningSocket.accept();
                    Player player;
                    try {
                        player = new Player(socket);
                    } catch (IOException e) {
                        socket.close();
                        log("클라이언트 스트림 생성 오류: " + e.getMessage());
                        continue;
                    }

                    player.start();
                }
            } catch (IOException e) {
                log("서버 접속 수락 오류: " + e.getMessage());
            }
        }
    }

    private int nextId() {
        for (int id = 1; id <= MAX_PLAYERS; id++) {
            boolean occupied = false;
            for (Player player : players) {
                if (player.id == id) occupied = true;
            }

            if (!occupied) return id;
        }
        throw new IllegalStateException("방이 가득 찼습니다");
    }

    private void handle(Player player, String line) {
        if (line.length() > 500) {
            player.send("ERROR TOO_LONG");
            return;
        }

        String[] parts = line.split(" ", 2);
        String command = parts[0];
        String value = parts.length == 2 ? parts[1].trim() : "";

        if (player.id == 0) {
            joinRoom(player, command, value);
            return;
        }

        switch (command) {
            case "NAME":
                if (started || value.isEmpty() || value.contains(" ")) player.send("ERROR INVALID_NAME");
                else {
                    player.name = value;
                    if (player.ready) broadcast("UNREADY " + player.id);
                    player.ready = false;
                    broadcast("NAME " + player.id + " " + value);
                }
                break;
            case "CHAR":
                int character;
                try { character = Integer.parseInt(value); }
                catch (NumberFormatException e) { player.send("ERROR INVALID_CHARACTER"); break; }
                boolean taken = false;
                for (Player other : players) {
                    if (other != player && other.character == character) taken = true;
                }
                if (started || character < 1 || character > MAX_PLAYERS || taken) player.send("ERROR INVALID_CHARACTER");
                else {
                    player.character = character;
                    if (player.ready) broadcast("UNREADY " + player.id);
                    player.ready = false;
                    broadcast("CHAR " + player.id + " " + character);
                }
                break;
            case "READY":
                ready(player);
                break;
            case "CHAT":
                if (value.isEmpty()) player.send("ERROR EMPTY_CHAT");
                else broadcast("CHAT " + player.id + " " + value);
                break;
            case "ROLL":
                roll(player);
                break;
            case "BUY_ITEM":
                buyItem(player, value);
                break;
            case "USE_ITEM":
                useItem(player, value);
                break;
            case "CLOSE_SHOP":
                if (player.shopping) { player.shopping = false; finishTurn(); }
                break;
            case "BEGIN":
                begin(player);
                break;
            case "CHOOSE":
                choose(player, value);
                break;
            case "BUY_TROPHY":
                buyTrophy(player, value);
                break;
            case "MINIGAME_SCORE":
                submitMiniGame(player, value);
                break;
            case "MINIGAME_READY":
                readyMiniGame(player);
                break;
            case "MINIGAME_COUNT":
                updateBookCount(player, value);
                break;
            case "RPS_CHOICE":
                chooseRps(player, value);
                break;
            case "EVENT_ACK":
                acknowledgeEvent(player);
                break;
            default:
                player.send("ERROR UNKNOWN_COMMAND");
        }
    }

    private void joinRoom(Player player, String command, String code) {
        boolean creating = command.equals("CREATE_ROOM");
        if (creating && roomCode != null) {
            player.send("ERROR ROOM_EXISTS");
            return;
        }
        if (!creating && (!command.equals("JOINROOM") || roomCode == null || !roomCode.equals(code))) {
            player.send("ERROR INVALID_ROOM");
            return;
        }
        if (players.size() == MAX_PLAYERS || started) {
            player.send("ERROR ROOM_FULL");
            return;
        }

        // 입장이 가능한지 확인한 뒤 방 코드를 발급한다.
        if (creating) {
            roomCode = Integer.toString(100 + random.nextInt(900));
            log("방 생성, 입장 코드: " + roomCode);
        }

        player.id = nextId();
        if (creating) hostPlayer = player;
        players.add(player);
        player.send("WELCOME " + player.id);
        if (creating) player.send("ROOM " + roomCode);

        // 새 참가자에게 기존 참가자의 선택과 준비 상태를 먼저 알려준다.
        for (Player other : players) {
            if (other == player) continue;
            player.send("JOIN " + other.id);
            if (other.name != null) player.send("NAME " + other.id + " " + other.name);
            if (other.character != 0) player.send("CHAR " + other.id + " " + other.character);
            if (other.ready) player.send("READY " + other.id);
        }

        broadcast("JOIN " + player.id);
        if (hostPlayer != null) broadcast("HOST " + hostPlayer.id);
        log("플레이어 " + player.id + " 방 입장");
    }

    private void ready(Player player) {
        if (started || player.name == null || player.character == 0) {
            player.send("ERROR NOT_CONFIGURED");
            return;
        }

        player.ready = true;
        broadcast("READY " + player.id);
    }

    private void begin(Player player) {
        if (player != hostPlayer) {
            player.send("ERROR NOT_HOST");
            return;
        }
        if (started || players.size() != MAX_PLAYERS || !players.stream().allMatch(p -> p.ready)) {
            player.send("ERROR NOT_READY");
            return;
        }
        started = true;
        round = 1;
        turn = 0;
        miniGameId = 0;
        miniScores.clear();
        miniReady.clear();
        trophies.reset();
        broadcast("START 1");
        for (Player participant : players) {
            participant.tileId = 0;
            participant.pendingSteps = 0;
            participant.pendingTrophyOffer = false;
            participant.coins = STARTING_COINS;
            participant.trophyCount = 0;
            participant.pendingEvent = null;
            participant.festivalState = 0;
            java.util.Arrays.fill(participant.items, false);
            participant.shopping = false;
            participant.waitingRoll = false;
            participant.diceItem = 0;
            participant.itemUsed = false;
            inventory(participant);
            broadcast("MOVE " + participant.id + " 0");
            broadcast("STATUS " + participant.id + " " + participant.coins
                + " " + participant.trophyCount);
        }
        Integer trophy = trophies.activateIfNeeded();
        broadcast("TROPHY " + (trophy == null ? "NONE" : trophy));
        announceTurn();
    }

    private void inventory(Player player) {
        player.send("INVENTORY " + player.coins + " " + player.items[0] + " "
            + player.items[1] + " " + player.items[2]);
    }

    private void buyItem(Player player, String value) {
        if (!started || players.get(turn) != player || !player.shopping) return;
        int item;
        try { item = Integer.parseInt(value); } catch (NumberFormatException e) { return; }
        if (item < 0 || item > 2) return;
        int price = new int[] {30, 50, 100}[item];
        if (player.items[item] || player.coins < price) return;
        player.coins -= price;
        player.items[item] = true;
        broadcast("STATUS " + player.id + " " + player.coins + " " + player.trophyCount);
        inventory(player);
    }

    private void useItem(Player player, String value) {
        if (!started || miniGameId != 0 || players.get(turn) != player
                || !player.waitingRoll || player.festivalState != 0 || player.itemUsed) return;
        String[] parts = value.split(" ");
        int item, face = 0;
        try {
            item = Integer.parseInt(parts[0]);
            if (parts.length > 1) face = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) { return; }
        if (item < 0 || item > 2 || !player.items[item]) return;
        if (item < 2 && player.diceItem != 0) return;
        if (item == 0 && (face < 1 || face > 6)) return;
        player.items[item] = false;
        player.itemUsed = true;
        if (item == 0) player.diceItem = face;
        if (item == 1) player.diceItem = -1;
        if (item == 2) broadcast("TROPHY " + trophies.relocate());
        inventory(player);
        player.send("ITEM_USED " + item);
    }

    private void roll(Player player) {
        if (!started || miniGameId != 0 || players.get(turn) != player || player.pendingSteps > 0
                || player.pendingTrophyOffer || player.pendingEvent != null || !player.waitingRoll) {
            player.send("ERROR NOT_YOUR_TURN");
            return;
        }

        player.waitingRoll = false;
        int dice = player.diceItem > 0 ? player.diceItem : random.nextInt(6) + 1;
        int multiplier = player.diceItem == -1 ? 2 : 1;
        player.diceItem = 0;
        broadcast("DICE_MULTIPLIER " + multiplier);
        broadcast("ROLL " + player.id + " " + dice);
        if (player.festivalState == 1) {
            if ((dice % 2 == 1) == player.festivalOdd) {
                player.festivalState = 0;
                player.tileId = player.festivalReturnTile;
                broadcast("FESTIVAL_ESCAPE " + player.id);
                broadcast("MOVE " + player.id + " " + player.tileId);
            } else {
                player.festivalState = 2;
                broadcast("FESTIVAL_FAIL " + player.id);
            }
            finishTurn();
            return;
        }
        player.pendingSteps = dice * multiplier;
        advance(player);
    }

    private void choose(Player player, String value) {
        if (!started || miniGameId != 0 || players.get(turn) != player || player.pendingSteps <= 0
                || player.pendingTrophyOffer) {
            player.send("ERROR NOT_YOUR_TURN");
            return;
        }
        int chosen;
        try { chosen = Integer.parseInt(value); }
        catch (NumberFormatException e) { player.send("ERROR INVALID_CHOICE"); return; }
        int[] options = board.next(player.tileId);
        boolean valid = false;
        for (int option : options) if (option == chosen) valid = true;
        if (options.length < 2 || !valid) {
            player.send("ERROR INVALID_CHOICE");
            return;
        }
        player.tileId = chosen;
        player.pendingSteps--;
        broadcast("MOVE " + player.id + " " + chosen);
        if (player.pendingSteps == 0 || !offerTrophy(player)) advance(player);
    }

    private void advance(Player player) {
        while (player.pendingSteps > 0) {
            int[] options = board.next(player.tileId);
            if (options.length == 0) {
                player.pendingSteps = 0;
                break;
            }
            if (options.length > 1) {
                player.send("CHOICE " + player.id + " " + player.tileId + " "
                    + player.pendingSteps + " " + options[0] + "|" + options[1]);
                responseTimer(player, "CHOICE", RESPONSE_SECONDS, () -> {
                    if (miniGameId == 0 && players.get(turn) == player && player.pendingSteps > 0)
                        choose(player, Integer.toString(options[0]));
                });
                return;
            }
            player.tileId = options[0];
            player.pendingSteps--;
            broadcast("MOVE " + player.id + " " + player.tileId);
            if (player.pendingSteps > 0 && offerTrophy(player)) return;
        }

        if (player.tileId == 10 || player.tileId == 22) {
            player.tileId = player.tileId == 10 ? 22 : 10;
            broadcast("MOVE " + player.id + " " + player.tileId);
        }
        if (player.tileId == 27) {
            player.shopping = true;
            player.send("SHOP_OPEN");
            responseTimer(player, "SHOP", RESPONSE_SECONDS, () -> {
                if (player.shopping) { player.shopping = false; player.send("SHOP_CLOSE"); finishTurn(); }
            });
            return;
        }
        if (events.isEventTile(player.tileId)) {
            player.pendingEvent = events.draw(random);
            broadcast("EVENT " + player.id + " " + player.pendingEvent.id());
            long sequence = ++eventSequence;
            responseTimer(player, "EVENT", RESPONSE_SECONDS, () -> {
                if (miniGameId == 0 && players.get(turn) == player
                        && player.pendingEvent != null && eventSequence == sequence)
                    acknowledgeEvent(player);
            });
            return;
        }

        offerTrophyOrFinish(player);
    }

    private void offerTrophyOrFinish(Player player) {
        if (!offerTrophy(player)) finishTurn();
    }

    private boolean offerTrophy(Player player) {
        Integer activeTrophy = trophies.activeTileId();
        if (activeTrophy != null && activeTrophy == player.tileId) {
            player.pendingTrophyOffer = true;
            player.send("TROPHY_OFFER " + player.id + " " + player.tileId
                + " " + TROPHY_PRICE + " " + player.coins);
            responseTimer(player, "TROPHY", RESPONSE_SECONDS, () -> {
                if (miniGameId == 0 && players.get(turn) == player && player.pendingTrophyOffer)
                    buyTrophy(player, "NO");
            });
            return true;
        }
        return false;
    }

    private void acknowledgeEvent(Player player) {
        if (!started || miniGameId != 0 || players.get(turn) != player || player.pendingEvent == null) {
            player.send("ERROR INVALID_EVENT_ACK");
            return;
        }
        EventDeck.Card card = player.pendingEvent;
        player.pendingEvent = null;
        boolean movedToTrophy = false;
        switch (card.effect()) {
            case "COIN":
                player.coins = Math.max(0, player.coins + card.value());
                broadcast("STATUS " + player.id + " " + player.coins + " " + player.trophyCount);
                break;
            case "MOVE_TO_FESTIVAL":
                player.festivalReturnTile = player.tileId;
                player.festivalOdd = random.nextBoolean();
                player.festivalState = 1;
                player.tileId = card.value();
                broadcast("MOVE " + player.id + " " + player.tileId);
                broadcast("FESTIVAL_RULE " + player.id + " "
                    + (player.festivalOdd ? "ODD" : "EVEN"));
                break;
            case "MOVE_TO_TROPHY":
                Integer target = trophies.activateIfNeeded();
                if (target != null) {
                    player.tileId = target;
                    broadcast("MOVE " + player.id + " " + target);
                    movedToTrophy = true;
                }
                break;
            case "RELOCATE_TROPHY":
                Integer relocated = trophies.relocate();
                broadcast("TROPHY " + (relocated == null ? "NONE" : relocated));
                break;
            default:
                throw new IllegalStateException("Unknown event effect: " + card.effect());
        }
        broadcast("EVENT_DONE " + player.id);
        if (movedToTrophy) offerTrophyOrFinish(player);
        else finishTurn();
    }

    private void buyTrophy(Player player, String value) {
        if (!started || miniGameId != 0 || players.get(turn) != player || !player.pendingTrophyOffer
                || (!value.equals("YES") && !value.equals("NO"))) {
            player.send("ERROR INVALID_TROPHY_CHOICE");
            return;
        }
        player.pendingTrophyOffer = false;
        player.responseToken++;
        player.send("TROPHY_OFFER_CLOSED");
        if (value.equals("YES")) {
            if (player.coins < TROPHY_PRICE) {
                player.send("ERROR NOT_ENOUGH_COINS");
            } else if (trophies.collectAt(player.tileId)) {
                player.coins -= TROPHY_PRICE;
                player.trophyCount++;
                broadcast("STATUS " + player.id + " " + player.coins
                    + " " + player.trophyCount);
                broadcast("TROPHY_COLLECT " + player.id + " " + player.tileId);
                Integer nextTrophy = trophies.activateIfNeeded();
                broadcast("TROPHY " + (nextTrophy == null ? "NONE" : nextTrophy));
            }
        }
        if (player.pendingSteps > 0) advance(player);
        else finishTurn();
    }

    private void finishTurn() {
        turn++;

        if (turn == MAX_PLAYERS) {
            turn = 0;
            miniGameId = random.nextInt(5) + 1;
            miniScores.clear();
            miniReady.clear();
            keyFinishOrder.clear();
            broadcast("MINIGAME " + round + " " + miniGameId);
            return;
        }
        announceTurn();
    }

    private void announceTurn() {
        Player current = players.get(turn);
        if (current.festivalState == 2) {
            current.festivalState = 0;
            current.tileId = current.festivalReturnTile;
            broadcast("FESTIVAL_RETURN " + current.id);
            broadcast("MOVE " + current.id + " " + current.tileId);
            finishTurn();
            return;
        }
        current.waitingRoll = true;
        current.itemUsed = false;
        broadcast("TURN " + round + " " + current.id);
        responseTimer(current, "ROLL", RESPONSE_SECONDS, () -> {
            if (miniGameId == 0 && players.get(turn) == current && current.pendingSteps == 0
                    && !current.pendingTrophyOffer && current.pendingEvent == null) roll(current);
        });
    }

    private void submitMiniGame(Player player, String value) {
        if (!started || miniGameId == 0 || miniGameId == 2
                || miniReady.size() != MAX_PLAYERS || miniStartNanos == 0
                || !miniReady.contains(player.id) || miniScores.containsKey(player.id)) {
            player.send("ERROR INVALID_MINIGAME_SCORE");
            return;
        }
        int score;
        try { score = Integer.parseInt(value); }
        catch (NumberFormatException e) { player.send("ERROR INVALID_MINIGAME_SCORE"); return; }
        if (score < 0 || score > 100000 || (miniGameId == 3 && score > 10000)
                || (miniGameId == 4 && (score < 3 || score > 18))
                || (miniGameId == 5 && score > 8)) {
            player.send("ERROR INVALID_MINIGAME_SCORE");
            return;
        }
        if (miniGameId == 4 && System.nanoTime() < miniStartNanos) return;
        miniScores.put(player.id, score);
        if (miniGameId == 4) keyFinishOrder.add(player.id);
        int finishTarget = miniGameId == 4 ? 3 : MAX_PLAYERS;
        broadcast("MINIGAME_WAIT " + miniScores.size() + " " + finishTarget);
        if (miniScores.size() < finishTarget) return;
        finishMiniGame();
    }

    private void readyMiniGame(Player player) {
        if (!started || miniGameId == 0
                || !miniReady.add(player.id)) return;
        broadcast("MINIGAME_READY_COUNT " + miniReady.size() + " " + MAX_PLAYERS);
        if (miniReady.size() == MAX_PLAYERS) {
            miniStartNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            broadcast("MINIGAME_START " + miniGameId + " 3000");
            int game = miniGameId;
            int activeRound = round;
            miniClock.schedule(() -> {
                synchronized (GameServer.this) {
                    if (!started || miniGameId != game || round != activeRound) return;
                    if (game == 2) {
                        beginRps();
                        return;
                    }
                    if (game == 4) return;
                    if (game == 1) broadcast("MINIGAME_GO");
                    for (Player participant : players) {
                        // Allow the client's full play duration plus time for score delivery.
                        int scoreWait = game == 3 ? 15 : game == 5 ? 18 : RESPONSE_SECONDS;
                        responseTimer(participant, "SCORE", scoreWait, () -> {
                            if (miniGameId == game && !miniScores.containsKey(participant.id))
                                submitMiniGame(participant, Integer.toString(game == 1 ? 100000
                                    : 0));
                        });
                    }
                }
            }, 3, TimeUnit.SECONDS);
        }
    }

    private void updateBookCount(Player player, String value) {
        if (!started || miniGameId != 3 || miniStartNanos == 0
                || !miniReady.contains(player.id) || miniScores.containsKey(player.id)) return;
        int count;
        try { count = Integer.parseInt(value); }
        catch (NumberFormatException e) { return; }
        if (count < 0 || count > 10000) return;
        broadcast("MINIGAME_COUNT " + player.id + " " + count);
    }

    private void beginRps() {
        for (int i = 0; i < MAX_PLAYERS; i++) rpsBracket[i] = players.get(i).id;
        for (int i = MAX_PLAYERS - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            int previous = rpsBracket[i];
            rpsBracket[i] = rpsBracket[j];
            rpsBracket[j] = previous;
        }
        Arrays.fill(rpsPlacements, 0);
        rpsMatch = 0;
        rpsChoices.clear();
        broadcast("RPS_BRACKET " + rpsBracket[0] + " " + rpsBracket[1]
            + " " + rpsBracket[2] + " " + rpsBracket[3]);
        broadcastRpsMatch();
    }

    private void broadcastRpsMatch() {
        rpsChoices.clear();
        int first = rpsFirst();
        int second = rpsSecond();
        broadcast("RPS_MATCH " + (rpsMatch + 1) + " " + first + " " + second);
        int match = rpsMatch;
        for (int id : new int[] { first, second }) {
            Player participant = players.stream().filter(p -> p.id == id).findFirst().orElseThrow();
            responseTimer(participant, "RPS", RESPONSE_SECONDS, () -> {
                if (miniGameId == 2 && rpsMatch == match && !rpsChoices.containsKey(id))
                    chooseRps(participant, Integer.toString(id == first ? 0 : 1));
            });
        }
    }

    private int rpsFirst() {
        return rpsMatch == 0 || rpsMatch == 3 ? rpsBracket[0]
            : rpsMatch == 1 ? rpsBracket[2] : rpsBracket[1];
    }

    private int rpsSecond() {
        return rpsMatch == 0 ? rpsBracket[1]
            : rpsMatch == 3 ? rpsBracket[2] : rpsBracket[3];
    }

    private void chooseRps(Player player, String value) {
        if (!started || miniGameId != 2 || rpsChoices.containsKey(player.id)) return;
        int choice;
        try { choice = Integer.parseInt(value); }
        catch (NumberFormatException e) { return; }
        if (choice < 0 || choice > 2) return;
        int first = rpsFirst();
        int second = rpsSecond();
        if (player.id != first && player.id != second) return;
        rpsChoices.put(player.id, choice);
        broadcast("RPS_LOCKED " + player.id);
        if (rpsChoices.size() < 2) return;
        int outcome = RockPaperScissorsGame.winner(rpsChoices.get(first), rpsChoices.get(second));
        broadcast("RPS_REVEAL " + first + " " + rpsChoices.get(first)
            + " " + second + " " + rpsChoices.get(second)
            + " " + (outcome == 0 ? 0 : outcome == 1 ? first : second));
        if (outcome == 0) {
            miniClock.schedule(() -> {
                synchronized (GameServer.this) {
                    if (started && miniGameId == 2) broadcastRpsMatch();
                }
            }, 2, TimeUnit.SECONDS);
            return;
        }
        int winner = outcome == 1 ? first : second;
        int loser = outcome == 1 ? second : first;
        if (rpsMatch == 0) {
            rpsBracket[0] = winner;
            rpsBracket[1] = loser;
        } else if (rpsMatch == 1) {
            rpsBracket[2] = winner;
            rpsBracket[3] = loser;
        } else if (rpsMatch == 2) {
            for (int i = 0; i < MAX_PLAYERS; i++) {
                int id = players.get(i).id;
                if (id == winner) rpsPlacements[i] = 3;
                if (id == loser) rpsPlacements[i] = 4;
            }
        } else {
            for (int i = 0; i < MAX_PLAYERS; i++) {
                int id = players.get(i).id;
                if (id == winner) rpsPlacements[i] = 1;
                if (id == loser) rpsPlacements[i] = 2;
            }
        }
        rpsMatch++;
        miniClock.schedule(() -> {
            synchronized (GameServer.this) {
                if (!started || miniGameId != 2) return;
                if (rpsMatch == 4) finishMiniGame();
                else broadcastRpsMatch();
            }
        }, 2, TimeUnit.SECONDS);
    }

    private void finishMiniGame() {
        int[] scores = new int[MAX_PLAYERS];
        if (miniGameId != 2) {
            for (int i = 0; i < MAX_PLAYERS; i++) scores[i] = miniScores.getOrDefault(players.get(i).id, 0);
        }
        int[] ranks = miniGameId == 2 ? rpsPlacements : MiniGameRanking.ranks(miniGameId, scores);
        if (miniGameId == 4) {
            for (int i = 0; i < MAX_PLAYERS; i++) {
                int place = keyFinishOrder.indexOf(players.get(i).id);
                ranks[i] = place < 0 ? MAX_PLAYERS : place + 1;
            }
        }
        StringBuilder results = new StringBuilder("MINIGAME_RESULT " + round + " " + miniGameId);
        for (int i = 0; i < MAX_PLAYERS; i++) {
            Player participant = players.get(i);
            int award = MiniGameRanking.reward(ranks[i]);
            participant.coins += award;
            results.append(" ").append(participant.id).append(":")
                .append(scores[i]).append(":").append(ranks[i]).append(":").append(award);
        }
        broadcast(results.toString());
        for (Player participant : players) {
            broadcast("STATUS " + participant.id + " " + participant.coins
                + " " + participant.trophyCount);
        }
        miniGameId = 0;
        miniStartNanos = 0;
        round++;
        if (round > 10) {
            started = false;
            for (Player remaining : players) remaining.ready = false;
            int[] trophyCounts = new int[MAX_PLAYERS];
            int[] coinCounts = new int[MAX_PLAYERS];
            for (int i = 0; i < MAX_PLAYERS; i++) {
                trophyCounts[i] = players.get(i).trophyCount;
                coinCounts[i] = players.get(i).coins;
            }
            int[] finalRanks = FinalRanking.ranks(trophyCounts, coinCounts);
            StringBuilder ending = new StringBuilder("END");
            for (int i = 0; i < MAX_PLAYERS; i++) {
                ending.append(" ").append(players.get(i).id).append(":")
                    .append(trophyCounts[i]).append(":").append(coinCounts[i])
                    .append(":").append(finalRanks[i]);
            }
            broadcast(ending.toString());
        } else {
            announceTurn();
        }
    }

    private void broadcast(String message) {
        for (Player player : players) player.send(message);
        log(message);
    }

    private class Player extends Thread {
        final Socket socket;
        final DataOutputStream out;
        int id;
        String name;
        int character;
        boolean ready;
        int tileId;
        int pendingSteps;
        int coins;
        int trophyCount;
        boolean pendingTrophyOffer;
        final boolean[] items = new boolean[3];
        boolean shopping;
        boolean waitingRoll;
        int diceItem;
        boolean itemUsed;
        EventDeck.Card pendingEvent;
        int festivalState; // 0: normal, 1: roll for escape, 2: return next turn
        int festivalReturnTile;
        boolean festivalOdd;
        long responseToken;

        Player(Socket socket) throws IOException {
            super("client-service");
            this.socket = socket;
            this.out = new DataOutputStream(socket.getOutputStream());
        }

        @Override
        public void run() {
            try (Socket connection = socket;
                 DataInputStream in = new DataInputStream(connection.getInputStream())) {
                while (true) {
                    String line = in.readUTF();
                    synchronized (GameServer.this) {
                        handle(this, line);
                    }
                }
            } catch (EOFException e) {
                log("플레이어 " + id + " 연결 종료");
            } catch (IOException e) {
                log("플레이어 " + id + " 연결 오류: " + e.getMessage());
            } finally {
                synchronized (GameServer.this) {
                    if (id != 0 && players.remove(this)) {
                        broadcast("LEAVE " + id);

                        if (hostPlayer == this) {
                            hostPlayer = players.isEmpty() ? null : players.get(0);
                            if (hostPlayer != null) broadcast("HOST " + hostPlayer.id);
                        }

                        if (started) {
                            started = false;
                            for (Player remaining : players) remaining.ready = false;
                            broadcast("STOP PLAYER_LEFT");
                        }

                        if (players.isEmpty()) {
                            roomCode = null;
                            hostPlayer = null;
                            log("방 종료: 모든 플레이어가 퇴장했습니다.");
                        }
                    }
                }
            }
        }

        void send(String message) {
            try {
                out.writeUTF(message);
                out.flush();
            } catch (IOException e) {
                log("플레이어 " + id + " 전송 실패: " + e.getMessage());
            }
        }
    }
}
