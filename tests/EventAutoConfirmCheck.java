import java.io.*;
import java.net.*;
import java.lang.reflect.*;
import java.security.SecureRandom;
import java.util.concurrent.*;
import java.util.function.Predicate;

public class EventAutoConfirmCheck {
    static final class Peer implements AutoCloseable {
        final Socket socket = new Socket("127.0.0.1", 5003);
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

        void send(String message) throws Exception { out.writeUTF(message); out.flush(); }

        String await(Predicate<String> predicate, int seconds) throws Exception {
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
            while (System.nanoTime() < until) {
                String message = inbox.poll(100, TimeUnit.MILLISECONDS);
                if (message != null && predicate.test(message)) return message;
            }
            throw new AssertionError("Timed out waiting for event response");
        }

        @Override public void close() throws Exception { socket.close(); }
    }

    public static void main(String[] args) throws Exception {
        Process server = new ProcessBuilder("java", "-cp", args[0], "AutoEventTestServer")
            .directory(new File(args[1])).redirectErrorStream(true)
            .redirectOutput(new File(args[0], "event-auto-server.log")).start();
        Peer[] players = new Peer[4];
        try {
            for (int attempt = 0; attempt < 50; attempt++) {
                try { players[0] = new Peer(); break; }
                catch (ConnectException error) { Thread.sleep(100); }
            }
            if (players[0] == null) throw new AssertionError("Server did not start");
            players[0].send("CREATE_ROOM");
            players[0].await(s -> s.equals("WELCOME 1"), 5);
            String room = players[0].await(s -> s.startsWith("ROOM "), 5).substring(5);
            players[0].send("NAME Player1"); players[0].send("CHAR 1"); players[0].send("READY");
            for (int i = 1; i < 4; i++) {
                players[i] = new Peer();
                players[i].send("JOINROOM " + room);
                int id = i + 1;
                players[i].await(s -> s.equals("WELCOME " + id), 5);
                players[i].send("NAME Player" + id);
                players[i].send("CHAR " + id);
                players[i].send("READY");
            }
            players[0].await(s -> s.equals("READY 4"), 5);
            players[0].send("BEGIN");
            players[0].await(s -> s.equals("TURN 1 1"), 5);
            players[0].send("ROLL");
            players[0].await(s -> s.equals("EVENT 1 1"), 5);
            long started = System.nanoTime();
            players[0].await(s -> s.equals("STATUS 1 80 0"), 13);
            players[0].await(s -> s.equals("EVENT_DONE 1"), 5);
            long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
            if (elapsed < 9000 || elapsed > 12500) throw new AssertionError("Auto confirm timing: " + elapsed);
            players[0].await(s -> s.equals("TURN 1 2"), 5);
            players[1].await(s -> s.equals("TURN 1 2"), 5);
            players[1].send("ROLL");
            players[1].await(s -> s.equals("EVENT 2 1"), 5);
            players[1].send("EVENT_ACK");
            players[1].await(s -> s.equals("STATUS 2 80 0"), 5);
            players[1].await(s -> s.equals("EVENT_DONE 2"), 5);
            players[1].await(s -> s.equals("TURN 1 3"), 5);
            Thread.sleep(10500);
            for (String message : players[1].inbox) {
                if (message.equals("EVENT_DONE 2") || message.equals("STATUS 2 110 0"))
                    throw new AssertionError("Event applied twice: " + message);
            }
            System.out.println("EVENT AUTO CONFIRM OK: " + elapsed + "ms, manual ACK applied once");
        } finally {
            for (Peer player : players) if (player != null) try { player.close(); } catch (Exception ignored) { }
            server.destroy();
            if (!server.waitFor(3, TimeUnit.SECONDS)) server.destroyForcibly();
        }
    }
}

class AutoEventTestServer {
    public static void main(String[] args) throws Exception {
        GameServer server = new GameServer();
        Field random = GameServer.class.getDeclaredField("random");
        random.setAccessible(true);
        random.set(server, new SecureRandom() {
            @Override public int nextInt(int bound) { return 0; }
        });
        Method run = GameServer.class.getDeclaredMethod("run", int.class);
        run.setAccessible(true);
        run.invoke(server, 5003);
        Thread.currentThread().join();
    }
}
