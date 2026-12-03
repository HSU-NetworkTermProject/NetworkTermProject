import java.io.*;
import java.lang.reflect.*;
import java.net.*;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;

public class AutoPlayCheck {
    static class Peer implements AutoCloseable {
        final Socket socket = new Socket("127.0.0.1", 5004);
        final DataOutputStream out = new DataOutputStream(socket.getOutputStream());
        final BlockingQueue<String> inbox = new LinkedBlockingQueue<>();
        Peer() throws Exception {
            Thread reader = new Thread(() -> {
                try (DataInputStream in = new DataInputStream(socket.getInputStream())) {
                    while (true) inbox.add(in.readUTF());
                } catch (IOException ignored) { }
            });
            reader.setDaemon(true);
            reader.start();
        }
        void send(String line) throws Exception { out.writeUTF(line); out.flush(); }
        String await(String prefix, int seconds) throws Exception {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
            while (System.nanoTime() < deadline) {
                String line = inbox.poll(100, TimeUnit.MILLISECONDS);
                if (line != null && line.startsWith(prefix)) return line;
            }
            throw new AssertionError("Timeout waiting for " + prefix);
        }
        @Override public void close() throws Exception { socket.close(); }
    }

    public static void main(String[] args) throws Exception {
        int mini = Integer.parseInt(args[2]);
        boolean trophy = args.length > 3 && args[3].equals("trophy");
        Process server = new ProcessBuilder("java", "-Dgame.responseSeconds=1", "-Dmini=" + mini,
            "-Dtrophy=" + trophy,
            "-cp", args[0], "AutoPlayTestServer").directory(new File(args[1]))
            .redirectErrorStream(true).redirectOutput(new File(args[0], "autoplay-" + mini + ".log"))
            .start();
        Peer[] peers = new Peer[4];
        try {
            for (int attempt = 0; attempt < 50; attempt++) {
                try { peers[0] = new Peer(); break; }
                catch (ConnectException error) { Thread.sleep(100); }
            }
            if (peers[0] == null) throw new AssertionError("Server did not start");
            peers[0].send("CREATE_ROOM");
            peers[0].await("WELCOME 1", 5);
            String code = peers[0].await("ROOM ", 5).substring(5);
            peers[0].send("NAME P1"); peers[0].send("CHAR 1"); peers[0].send("READY");
            for (int i = 1; i < 4; i++) {
                peers[i] = new Peer();
                peers[i].send("JOINROOM " + code);
                peers[i].await("WELCOME " + (i + 1), 5);
                peers[i].send("NAME P" + (i + 1));
                peers[i].send("CHAR " + (i + 1));
                peers[i].send("READY");
            }
            peers[0].await("READY 4", 5);
            peers[0].send("BEGIN");
            // No player sends a game action after BEGIN. Every turn and minigame must advance itself.
            String target = trophy ? "TURN 3 1" : mini == 1 ? "END " : "TURN 2 1";
            String result = peers[0].await(target, mini == 1 ? 180 : 55);
            String log = java.nio.file.Files.readString(
                java.nio.file.Path.of(args[0], "autoplay-" + mini + ".log"),
                java.nio.charset.StandardCharsets.ISO_8859_1);
            for (String required : new String[] { "ACTION_TIMER ROLL", "ACTION_TIMER CHOICE",
                    "MINIGAME 1 " + mini, "MINIGAME_RESULT 1 " + mini }) {
                if (!log.contains(required)) throw new AssertionError("Missing " + required);
            }
            if (mini == 2 && !log.contains("ACTION_TIMER RPS"))
                throw new AssertionError("RPS timeout not exercised");
            if (mini != 2 && (!log.contains("ACTION_TIMER READY")
                    || !log.contains("ACTION_TIMER SCORE")))
                throw new AssertionError("Mini game timeout not exercised");
            if (trophy && !log.contains("ACTION_TIMER TROPHY"))
                throw new AssertionError("Trophy purchase timeout not exercised");
            System.out.println("AUTOPLAY " + mini + " OK: " + result);
        } finally {
            for (Peer peer : peers) if (peer != null) try { peer.close(); } catch (Exception ignored) { }
            server.destroy();
            if (!server.waitFor(3, TimeUnit.SECONDS)) server.destroyForcibly();
        }
    }
}

class AutoPlayTestServer {
    public static void main(String[] args) throws Exception {
        GameServer server = new GameServer();
        Field random = GameServer.class.getDeclaredField("random");
        random.setAccessible(true);
        random.set(server, new SecureRandom() {
            int diceRolls;
            @Override public int nextInt(int bound) {
                if (bound == 6) return Boolean.getBoolean("trophy") && diceRolls++ >= 4 ? 0 : 5;
                return bound == 5 ? Integer.getInteger("mini", 1) - 1 : 0;
            }
        });
        Method run = GameServer.class.getDeclaredMethod("run", int.class);
        run.setAccessible(true);
        run.invoke(server, 5004);
        Thread.currentThread().join();
    }
}
