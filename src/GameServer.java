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
    // Temporary test balance until minigame coin rewards are implemented.
    private static final int STARTING_COINS = 100;
    private static final int TROPHY_PRICE = 100;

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
    private BoardRouteMap board;
    private TrophyManager trophies;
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
        trophies.reset();
        broadcast("START 1");
        for (Player participant : players) {
            participant.tileId = 0;
            participant.pendingSteps = 0;
            participant.pendingTrophyOffer = false;
            participant.coins = STARTING_COINS;
            participant.trophyCount = 0;
            broadcast("MOVE " + participant.id + " 0");
            broadcast("STATUS " + participant.id + " " + participant.coins
                + " " + participant.trophyCount);
        }
        Integer trophy = trophies.activateIfNeeded();
        broadcast("TROPHY " + (trophy == null ? "NONE" : trophy));
        broadcast("TURN " + round + " " + players.get(turn).id);
    }

    private void roll(Player player) {
        if (!started || miniGameId != 0 || players.get(turn) != player || player.pendingSteps > 0
                || player.pendingTrophyOffer) {
            player.send("ERROR NOT_YOUR_TURN");
            return;
        }

        int dice = random.nextInt(6) + 1;
        broadcast("ROLL " + player.id + " " + dice);
        player.pendingSteps = dice;
        advance(player);
    }

    private void choose(Player player, String value) {
        if (!started || miniGameId != 0 || players.get(turn) != player || player.pendingSteps <= 0) {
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
        advance(player);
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
                return;
            }
            player.tileId = options[0];
            player.pendingSteps--;
            broadcast("MOVE " + player.id + " " + player.tileId);
        }

        Integer activeTrophy = trophies.activeTileId();
        if (activeTrophy != null && activeTrophy == player.tileId) {
            player.pendingTrophyOffer = true;
            player.send("TROPHY_OFFER " + player.id + " " + player.tileId
                + " " + TROPHY_PRICE + " " + player.coins);
            return;
        }

        finishTurn();
    }

    private void buyTrophy(Player player, String value) {
        if (!started || miniGameId != 0 || players.get(turn) != player || !player.pendingTrophyOffer
                || (!value.equals("YES") && !value.equals("NO"))) {
            player.send("ERROR INVALID_TROPHY_CHOICE");
            return;
        }
        player.pendingTrophyOffer = false;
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
        finishTurn();
    }

    private void finishTurn() {
        turn++;

        if (turn == MAX_PLAYERS) {
            turn = 0;
            miniGameId = random.nextInt(3) + 1;
            miniScores.clear();
            broadcast("MINIGAME " + round + " " + miniGameId);
            return;
        }
        broadcast("TURN " + round + " " + players.get(turn).id);
    }

    private void submitMiniGame(Player player, String value) {
        if (!started || miniGameId == 0 || miniScores.containsKey(player.id)) {
            player.send("ERROR INVALID_MINIGAME_SCORE");
            return;
        }
        int score;
        try { score = Integer.parseInt(value); }
        catch (NumberFormatException e) { player.send("ERROR INVALID_MINIGAME_SCORE"); return; }
        if (score < 0 || score > 100000 || (miniGameId == 3 && score > 10000)
                || (miniGameId == 2 && score > 2)) {
            player.send("ERROR INVALID_MINIGAME_SCORE");
            return;
        }
        miniScores.put(player.id, score);
        broadcast("MINIGAME_WAIT " + miniScores.size() + " " + MAX_PLAYERS);
        if (miniScores.size() != MAX_PLAYERS) return;
        StringBuilder results = new StringBuilder("MINIGAME_RESULT " + round + " " + miniGameId);
        for (Player participant : players) {
            results.append(" ").append(participant.id).append(":")
                .append(miniScores.get(participant.id));
        }
        broadcast(results.toString());
        miniGameId = 0;
        round++;
        if (round > 10) {
            started = false;
            for (Player remaining : players) remaining.ready = false;
            broadcast("END");
        } else {
            broadcast("TURN " + round + " " + players.get(turn).id);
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
