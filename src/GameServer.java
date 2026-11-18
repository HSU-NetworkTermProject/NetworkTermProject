import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

public class GameServer {
    private static final int PORT = 5000;
    private static final int MAX_PLAYERS = 4;
    private final List<Player> players = new ArrayList<>();
    private final SecureRandom random = new SecureRandom();
    private boolean started;
    private int turn;
    private int round;

    public static void main(String[] args) throws IOException {
        new GameServer().run();
    }

    private void run() throws IOException {
        try (ServerSocket server = new ServerSocket(PORT)) {
            System.out.println("공강파티 서버 대기 중: " + PORT);
            while (true) {
                Socket socket = server.accept();
                Player player;
                synchronized (this) {
                    if (players.size() == MAX_PLAYERS || started) {
                        new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8).println("ERROR ROOM_FULL");
                        socket.close();
                        continue;
                    }
                    player = new Player(socket, nextId());
                    players.add(player);
                    player.send("WELCOME " + player.id);
                    for (Player other : players) {
                        if (other == player) continue;
                        player.send("JOIN " + other.id);
                        if (other.name != null) player.send("NAME " + other.id + " " + other.name);
                        if (other.character != 0) player.send("CHAR " + other.id + " " + other.character);
                        if (other.ready) player.send("READY " + other.id);
                    }
                    broadcast("JOIN " + player.id);
                }
                new Thread(() -> serve(player), "player-" + player.id).start();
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

    private void serve(Player player) {
        try (Socket socket = player.socket;
             BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                synchronized (this) {
                    if (!players.contains(player)) break;
                    handle(player, line);
                }
            }
        } catch (IOException e) {
            System.err.println("플레이어 " + player.id + " 연결 종료: " + e.getMessage());
        } finally {
            synchronized (this) {
                players.remove(player);
                broadcast("LEAVE " + player.id);
                if (started) {
                    started = false;
                    for (Player remaining : players) remaining.ready = false;
                    broadcast("STOP PLAYER_LEFT");
                }
            }
        }
    }

    private void handle(Player player, String line) {
        if (line.length() > 500) {
            player.send("ERROR TOO_LONG");
            return;
        }
        String[] parts = line.split(" ", 2);
        String command = parts[0];
        String value = parts.length == 2 ? parts[1].trim() : "";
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
                if (started || player.name == null || player.character == 0) player.send("ERROR NOT_CONFIGURED");
                else {
                    player.ready = true;
                    broadcast("READY " + player.id);
                    if (players.size() == MAX_PLAYERS && players.stream().allMatch(p -> p.ready)) {
                        started = true;
                        round = 1;
                        turn = 0;
                        broadcast("START 1");
                        broadcast("TURN " + round + " " + players.get(turn).id);
                    }
                }
                break;
            case "CHAT":
                if (value.isEmpty()) player.send("ERROR EMPTY_CHAT");
                else broadcast("CHAT " + player.id + " " + value);
                break;
            case "ROLL":
                if (!started || players.get(turn) != player) player.send("ERROR NOT_YOUR_TURN");
                else {
                    broadcast("ROLL " + player.id + " " + (random.nextInt(6) + 1));
                    turn++;
                    if (turn == MAX_PLAYERS) {
                        turn = 0;
                        round++;
                    }
                    if (round > 10) {
                        started = false;
                        for (Player remaining : players) remaining.ready = false;
                        broadcast("END");
                    } else broadcast("TURN " + round + " " + players.get(turn).id);
                }
                break;
            default:
                player.send("ERROR UNKNOWN_COMMAND");
        }
    }

    private void broadcast(String message) {
        for (Player player : players) player.send(message);
        System.out.println(message);
    }

    private static class Player {
        final Socket socket;
        final PrintWriter out;
        final int id;
        String name;
        int character;
        boolean ready;

        Player(Socket socket, int id) throws IOException {
            this.socket = socket;
            this.id = id;
            this.out = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);
        }

        void send(String message) {
            out.println(message);
        }
    }
}
