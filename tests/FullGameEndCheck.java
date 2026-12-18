import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
public class FullGameEndCheck {
    static class Peer implements AutoCloseable {
        final Socket socket;
        final DataOutputStream out;
        final BlockingQueue<String> inbox = new LinkedBlockingQueue<>();
        Peer() throws Exception {
            socket = new Socket("127.0.0.1", 5002);
            out = new DataOutputStream(socket.getOutputStream());
            DataInputStream in = new DataInputStream(socket.getInputStream());
            Thread reader = new Thread(() -> {
                try { while (true) inbox.add(in.readUTF()); }
                catch (IOException ignored) { }
            });
            reader.setDaemon(true);
            reader.start();
        }
        synchronized void send(String value) throws Exception { out.writeUTF(value); out.flush(); }
        String await(Predicate<String> predicate) throws Exception {
            long until = System.currentTimeMillis() + 15000;
            while (System.currentTimeMillis() < until) {
                String message = inbox.poll(100, TimeUnit.MILLISECONDS);
                if (message != null && predicate.test(message)) return message;
            }
            throw new AssertionError("Timed out waiting for server message");
        }
        public void close() throws Exception { socket.close(); }
    }
    static int score(int id) { return 150 + id * 20; }
    public static void main(String[] args) throws Exception {
        Process server = new ProcessBuilder("java", "-cp", args[0], "EndingTestServer")
            .directory(new File(args[1])).redirectErrorStream(true)
            .redirectOutput(Path.of(args[0], "ending-server.log").toFile()).start();
        Peer[] players = new Peer[4];
        try {
            for (int attempt = 0; attempt < 50; attempt++) {
                try { players[0] = new Peer(); break; }
                catch (ConnectException error) { Thread.sleep(100); }
            }
            if (players[0] == null) throw new AssertionError("Server did not start");
            players[0].send("CREATE_ROOM");
            players[0].await(s -> s.equals("WELCOME 1"));
            String room = players[0].await(s -> s.startsWith("ROOM ")).substring(5);
            players[0].send("NAME Player1"); players[0].send("CHAR 1"); players[0].send("READY");
            for (int i = 1; i < 4; i++) {
                players[i] = new Peer();
                players[i].send("JOINROOM " + room);
                final int id = i + 1;
                players[i].await(s -> s.equals("WELCOME " + id));
                players[i].send("NAME Player" + id);
                players[i].send("CHAR " + id);
                players[i].send("READY");
            }
            players[0].await(s -> s.equals("READY 4"));
            players[0].send("BEGIN");
            players[0].await(s -> s.equals("START 1"));
            String ending = null;
            for (int round = 1; round <= 10; round++) {
                for (int i = 0; i < 4; i++) {
                    final int currentRound = round, id = i + 1;
                    Peer player = players[i];
                    player.await(s -> s.equals("TURN " + currentRound + " " + id));
                    player.send("ROLL");
                    while (true) {
                        String message = player.inbox.poll(15, TimeUnit.SECONDS);
                        if (message == null) throw new AssertionError("Turn timeout round=" + round + " player=" + id);
                        if (message.startsWith("ERROR ")) throw new AssertionError(message);
                        if (message.startsWith("CHOICE " + id + " "))
                            player.send("CHOOSE " + message.split(" ")[4].split("\\|")[0]);
                        if (message.startsWith("TROPHY_OFFER " + id + " ")) {
                            boolean buy = round == 2 && id == 1;
                            player.send(buy ? "BUY_TROPHY YES" : "BUY_TROPHY NO");
                            if (buy) {
                                String[] offer = message.split(" ");
                                int remaining = Integer.parseInt(offer[4]) - Integer.parseInt(offer[3]);
                                player.await(s -> s.equals("STATUS 1 " + remaining + " 1"));
                            }
                        }
                        if (message.startsWith("EVENT " + id + " ")) player.send("EVENT_ACK");
                        if (i < 3 && message.equals("TURN " + round + " " + (id + 1))) break;
                        if (i == 3 && message.startsWith("MINIGAME " + round + " ")) break;
                    }
                    if (i > 0 && i < 3) {
                        final int next = i + 2;
                        players[0].await(s -> s.equals("TURN " + currentRound + " " + next));
                    }
                }
                final int currentRound = round;
                String mini = players[0].await(s -> s.startsWith("MINIGAME " + currentRound + " "));
                int gameId = Integer.parseInt(mini.split(" ")[2]);
                if (gameId != 1) throw new AssertionError("Test server should select reaction game: " + gameId);
                for (Peer player : players) player.send("MINIGAME_READY");
                players[0].await(s -> s.startsWith("MINIGAME_START "));
                for (int i = 0; i < 4; i++) {
                    int result = round > 1 && i == 0 ? score(4) : score(i);
                    players[i].send("MINIGAME_SCORE " + result);
                }
                players[0].await(s -> s.startsWith("MINIGAME_RESULT " + currentRound + " "));
                System.out.println("Round " + round + " completed");
            }
            ending = players[0].await(s -> s.startsWith("END "));
            String[] entries = ending.split(" ");
            if (entries.length != 5) throw new AssertionError("Expected four final standings: " + ending);
            int[] trophies = new int[4], coins = new int[4], ranks = new int[4];
            for (int i = 1; i < entries.length; i++) {
                String[] values = entries[i].split(":");
                if (values.length != 4 || Integer.parseInt(values[3]) < 1)
                    throw new AssertionError("Invalid standing: " + entries[i]);
                int id = Integer.parseInt(values[0]) - 1;
                trophies[id] = Integer.parseInt(values[1]);
                coins[id] = Integer.parseInt(values[2]);
                ranks[id] = Integer.parseInt(values[3]);
            }
            if (!Arrays.equals(ranks, FinalRanking.ranks(trophies, coins)))
                throw new AssertionError("Incorrect final ranks: " + ending);
            if (trophies[0] != 1 || ranks[0] != 1 || coins[1] <= coins[0] || trophies[1] != 0)
                throw new AssertionError("Expected trophy winner ahead of a richer player: " + ending);
            Files.writeString(Path.of(args[0], "ending-message.txt"), ending);
            System.out.println("END OK: " + ending);
            for (Peer player : players) player.send("READY");
            Set<String> ready = new HashSet<>();
            while (ready.size() < 4) ready.add(players[0].await(s -> s.startsWith("READY ")));
            players[0].send("BEGIN");
            for (Peer player : players) {
                player.await(s -> s.equals("START 1"));
                for (int id = 1; id <= 4; id++) {
                    String move = "MOVE " + id + " 0";
                    String balance = "STATUS " + id + " 50 0";
                    player.await(move::equals);
                    player.await(balance::equals);
                }
                player.await(s -> s.equals("TURN 1 1"));
            }
            System.out.println("REMATCH OK");
        } finally {
            for (Peer player : players) if (player != null) try { player.close(); } catch (Exception ignored) { }
            server.destroy();
            if (!server.waitFor(3, TimeUnit.SECONDS)) server.destroyForcibly();
        }
    }
}
