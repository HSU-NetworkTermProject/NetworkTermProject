import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.lang.reflect.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.*;
import javax.swing.*;
import java.awt.event.ActionEvent;

public class NetworkGameFlowCheck {
    static class Peer implements AutoCloseable {
        final Socket socket;
        final DataOutputStream out;
        final BlockingQueue<String> inbox = new LinkedBlockingQueue<>();
        Peer() throws Exception {
            socket = new Socket("127.0.0.1", 5001);
            socket.setSoTimeout(45000);
            out = new DataOutputStream(socket.getOutputStream());
            DataInputStream in = new DataInputStream(socket.getInputStream());
            Thread reader = new Thread(() -> {
                try { while (true) inbox.add(in.readUTF()); }
                catch (IOException ignored) { }
            });
            reader.setDaemon(true);
            reader.start();
        }
        synchronized void send(String line) throws Exception { out.writeUTF(line); out.flush(); }
        String await(Predicate<String> predicate) throws Exception {
            long until = System.currentTimeMillis() + 15000;
            while (System.currentTimeMillis() < until) {
                String message = inbox.poll(100, TimeUnit.MILLISECONDS);
                if (message != null && predicate.test(message)) return message;
            }
            throw new AssertionError("Timed out waiting for protocol message");
        }
        public void close() throws Exception { socket.close(); }
    }
    static Field field(Class<?> type, String name) throws Exception {
        Field value = type.getDeclaredField(name); value.setAccessible(true); return value;
    }
    static Object edt(Callable<Object> action) throws Exception {
        FutureTask<Object> task = new FutureTask<>(action);
        SwingUtilities.invokeAndWait(task);
        return task.get();
    }
    static void waitFor(Callable<Boolean> condition, String label) throws Exception {
        long until = System.currentTimeMillis() + 15000;
        while (System.currentTimeMillis() < until) {
            if (condition.call()) return;
            Thread.sleep(50);
        }
        throw new AssertionError("Timed out: " + label);
    }
    static void botTurn(Peer bot, int id, int next) throws Exception {
        bot.await(s -> s.equals("TURN 1 " + id));
        bot.send("ROLL");
        int result = 0, moves = 0;
        while (true) {
            String message = bot.inbox.poll(15, TimeUnit.SECONDS);
            if (message == null) throw new AssertionError("Bot turn timeout " + id);
            if (message.startsWith("ERROR ")) throw new AssertionError(message);
            if (message.startsWith("ROLL " + id + " ")) result = Integer.parseInt(message.split(" ")[2]);
            if (message.startsWith("MOVE " + id + " ")) moves++;
            if (message.startsWith("CHOICE " + id + " ")) bot.send("CHOOSE " + message.split(" ")[4].split("\\|")[0]);
            if (message.startsWith("TROPHY_OFFER " + id + " ")) bot.send("BUY_TROPHY NO");
            if (message.equals("TURN 1 " + next)) break;
        }
        if (result < 1 || result > 6 || moves != result)
            throw new AssertionError("Bot " + id + " rolled " + result + " but moved " + moves);
        System.out.println("Bot " + id + ": roll=" + result + ", moves=" + moves);
    }
    public static void main(String[] args) throws Exception {
        Path log = Path.of(args[0], "server-e2e-" + args[2] + ".log");
        Process server = new ProcessBuilder("java", "-Dmini=" + args[2], "-cp", args[0], "DeterministicGameServer")
            .directory(new File(args[1])).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        Peer[] bots = new Peer[3];
        JFrame gui = null;
        try {
            for (int attempt = 0; attempt < 50; attempt++) {
                try { bots[0] = new Peer(); break; }
                catch (ConnectException error) { Thread.sleep(100); }
            }
            if (bots[0] == null) throw new AssertionError("Server did not listen");
            bots[0].send("CREATE_ROOM");
            bots[0].await(s -> s.equals("WELCOME 1"));
            String code = bots[0].await(s -> s.startsWith("ROOM ")).substring(5);
            bots[0].send("NAME Bot1"); bots[0].send("CHAR 1"); bots[0].send("READY");
            for (int i = 1; i < 3; i++) {
                bots[i] = new Peer();
                bots[i].send("JOINROOM " + code);
                final int id = i + 1;
                bots[i].await(s -> s.equals("WELCOME " + id));
                bots[i].send("NAME Bot" + id);
                bots[i].send("CHAR " + id);
                bots[i].send("READY");
            }
            Class<?> type = Class.forName("GameClient");
            Constructor<?> constructor = type.getDeclaredConstructor(); constructor.setAccessible(true);
            gui = (JFrame) edt(() -> {
                JFrame frame = (JFrame) constructor.newInstance();
                frame.setTitle("자동 4인 통합 테스트");
                frame.setSize(1280, 720);
                ((JTextField) field(type, "nameField").get(frame)).setText("Tester");
                ((JTextField) field(type, "roomCodeField").get(frame)).setText(code);
                ((JTextField) field(type, "portField").get(frame)).setText("5001");
                frame.setVisible(true);
                JButton join = (JButton) field(type, "joinButton").get(frame);
                join.doClick(); // 방 코드 입력 영역 열기
                join.doClick(); // 입력한 코드로 참가
                return frame;
            });
            JFrame frame = gui;
            waitFor(() -> (int) edt(() -> field(type, "myId").get(frame)) == 4, "GUI join");
            edt(() -> {
                ((JComboBox<?>) field(type, "characterBox").get(frame)).setSelectedIndex(4);
                return null;
            });
            bots[0].await(s -> s.equals("CHAR 4 4"));
            edt(() -> { ((JButton) field(type, "readyButton").get(frame)).doClick(); return null; });
            bots[0].await(s -> s.equals("READY 4"));
            bots[0].send("BEGIN");
            JButton map = (JButton) field(type, "mapButton").get(frame);
            waitFor(() -> (boolean) edt(() -> map.isShowing()
                && ((JLabel) field(type, "turnLabel").get(frame)).getText().contains("Bot1")), "other player's turn");
            edt(() -> { map.doClick(); return null; });
            if (!"턴 화면으로".equals(edt(map::getText))) throw new AssertionError("Overview unavailable");
            for (int i = 0; i < 3; i++) {
                botTurn(bots[i], i + 1, i + 2);
                if (i > 0) {
                    final int next = i + 2;
                    bots[0].await(s -> s.equals("TURN 1 " + next));
                }
            }
            BoardGamePanel board = (BoardGamePanel) field(type, "boardPanel").get(frame);
            waitFor(() -> (boolean) edt(() -> field(BoardGamePanel.class, "rollAvailable").get(board)), "GUI roll available");
            JProgressBar bar = (JProgressBar) field(type, "actionBar").get(frame);
            waitFor(() -> (boolean) edt(bar::isVisible), "response progress bar");
            int before = (int) edt(bar::getValue);
            Thread.sleep(150);
            if ((int) edt(bar::getValue) <= before || !bar.getString().contains("초"))
                throw new AssertionError("Countdown did not fill");
            edt(() -> {
                board.dispatchEvent(new MouseEvent(board, MouseEvent.MOUSE_CLICKED,
                    System.currentTimeMillis(), 0, board.getWidth() / 2, board.getHeight() / 2, 1, false));
                return null;
            });
            String roll = bots[0].await(s -> s.startsWith("ROLL 4 "));
            int result = Integer.parseInt(roll.split(" ")[2]);
            int moves = 0, finalTile = -1, gameId = -1;
            boolean clickedChoice = false;
            boolean waitForAutoChoice = args.length > 3 && args[3].equals("auto-choice");
            boolean sawChoice = false;
            long until = System.currentTimeMillis() + 15000;
            while (System.currentTimeMillis() < until) {
                int[] targets = (int[]) edt(() -> field(BoardGamePanel.class, "choiceTargets").get(board));
                if (targets.length > 0) sawChoice = true;
                if (targets.length > 0 && !waitForAutoChoice && !clickedChoice) {
                    Method point = BoardGamePanel.class.getDeclaredMethod("tileOnScreen", int.class);
                    point.setAccessible(true);
                    int target = targets[0];
                    if (!"턴 화면으로".equals(edt(map::getText))) {
                        edt(() -> { map.doClick(); return null; });
                    }
                    int[] pixel = (int[]) edt(() -> point.invoke(board, target));
                    edt(() -> {
                        board.dispatchEvent(new MouseEvent(board, MouseEvent.MOUSE_CLICKED,
                            System.currentTimeMillis(), 0, pixel[0], pixel[1] - 15, 1, false));
                        return null;
                    });
                    clickedChoice = true;
                }
                String message = bots[0].inbox.poll(50, TimeUnit.MILLISECONDS);
                if (message == null) continue;
                if (message.startsWith("ERROR ")) throw new AssertionError(message);
                if (message.startsWith("MOVE 4 ")) {
                    moves++;
                    finalTile = Integer.parseInt(message.split(" ")[2]);
                }
                if (message.startsWith("MINIGAME 1 ")) {
                    gameId = Integer.parseInt(message.split(" ")[2]);
                    break;
                }
            }
            if (gameId < 1 || moves != result) throw new AssertionError("GUI roll=" + result + ", moves=" + moves + ", mini=" + gameId);
            if (!waitForAutoChoice && !clickedChoice) throw new AssertionError("Expected overview branch click");
            final int targetTile = finalTile;
            waitFor(() -> (int) edt(() -> {
                Map<?,?> positions = (Map<?,?>) field(BoardGamePanel.class, "players").get(board);
                return positions.get(4);
            }) == targetTile, "GUI animated movement");
            if (waitForAutoChoice) {
                if (!sawChoice) throw new AssertionError("Expected a branch before timeout");
                waitFor(() -> ((int[]) edt(() -> field(BoardGamePanel.class, "choiceTargets")
                    .get(board))).length == 0, "branch arrows cleared after automatic move");
            }
            JLayeredPane area = (JLayeredPane) field(type, "gameArea").get(frame);
            waitFor(() -> edt(() -> field(type, "miniGamePanel").get(frame)) != null, "mini game panel");
            NetworkMiniGamePanel mini = (NetworkMiniGamePanel) edt(() -> field(type, "miniGamePanel").get(frame));
            if (mini.getParent() != area) throw new AssertionError("Mini game opened outside board");
            edt(() -> {
                map.doClick();
                if (area.getPosition(board) < 0 || JLayeredPane.getLayer(board) <= JLayeredPane.getLayer(mini))
                    throw new AssertionError("Mini game obscures overview");
                map.doClick();
                if (JLayeredPane.getLayer(board) >= JLayeredPane.getLayer(mini))
                    throw new AssertionError("Could not return to mini game");
                return null;
            });
            if (!(boolean) edt(() -> mini.getWidth() >= mini.getPreferredSize().width
                && mini.getHeight() >= mini.getPreferredSize().height))
                throw new AssertionError("Mini game clipped at 1280×720");
            for (Window window : Window.getWindows()) {
                if (window instanceof JFrame && window != frame && window.isVisible())
                    throw new AssertionError("Unexpected separate game window");
            }
            System.out.println("GUI: roll=" + result + ", moves=" + moves + ", finalTile=" + finalTile
                + ", arrowClicked=" + clickedChoice + ", miniGame=" + gameId + " in board");
            if (gameId != 2) {
                for (Peer bot : bots) bot.send("MINIGAME_READY");
                edt(() -> {
                    JPanel buttons = (JPanel) field(NetworkMiniGamePanel.class, "buttons").get(mini);
                    ((JButton) buttons.getComponent(0)).doClick();
                    return null;
                });
                bots[0].await(s -> s.startsWith("MINIGAME_START "));
                for (int i = 0; i < 3; i++) bots[i].send("MINIGAME_SCORE " + score(gameId, i));
                playMiniGame(mini, gameId);
            } else {
                int matches = 0;
                while (matches < 4) {
                    String message = bots[0].await(s -> s.startsWith("RPS_MATCH "));
                    String[] p = message.split(" ");
                    int first = Integer.parseInt(p[2]), second = Integer.parseInt(p[3]);
                    for (int id : new int[] {first, second}) {
                        String choice = "RPS_CHOICE " + (id == first ? 0 : 1);
                        if (id == 4) {
                            int selected = id == first ? 0 : 1;
                            waitFor(() -> (boolean) edt(() -> {
                                JPanel buttons = (JPanel) field(NetworkMiniGamePanel.class, "buttons").get(mini);
                                return buttons.getComponentCount() == 3;
                            }), "RPS choice buttons");
                            clickMiniButton(mini, selected);
                        }
                        else bots[id - 1].send(choice);
                    }
                    matches++;
                }
            }
            String miniResult = bots[0].await(s -> s.startsWith("MINIGAME_RESULT "));
            System.out.println(miniResult);
            if (gameId == 3 && !miniResult.contains("4:65:1:50"))
                throw new AssertionError("Expected 65 pages, first place and 50 coins: " + miniResult);
            waitFor(() -> (boolean) edt(() -> {
                JPanel buttons = (JPanel) field(NetworkMiniGamePanel.class, "buttons").get(mini);
                return buttons.getComponentCount() > 0
                    && ((JButton) buttons.getComponent(0)).getText().equals("보드로 돌아가기");
            }), "mini game result");
            edt(() -> {
                JPanel buttons = (JPanel) field(NetworkMiniGamePanel.class, "buttons").get(mini);
                ((JButton) buttons.getComponent(0)).doClick();
                return null;
            });
            if (mini.getParent() != null) throw new AssertionError("Mini game did not return to board");
            System.out.println("Mini game result and return: OK");
            System.out.println("FULL ROUND OK");
            if (waitForAutoChoice) {
                bots[0].close();
                waitFor(() -> (boolean) edt(() -> {
                    JLabel hint = (JLabel) field(type, "lobbyHint").get(frame);
                    return hint.isShowing() && hint.getText().contains("Bot1님이 나가 게임이 중단");
                }), "player departure notice in lobby");
                System.out.println("AUTO CHOICE AND DEPARTURE OK");
            }
        } finally {
            if (gui != null) {
                JFrame frame = gui;
                try { edt(() -> {
                    Socket socket = (Socket) field(GameClient.class, "socket").get(frame);
                    if (socket != null) socket.close();
                    frame.dispose();
                    return null;
                }); } catch (Exception ignored) { }
            }
            for (Peer bot : bots) if (bot != null) try { bot.close(); } catch (Exception ignored) { }
            server.destroy();
            if (!server.waitFor(3, TimeUnit.SECONDS)) server.destroyForcibly();
        }
    }
    static int score(int game, int player) {
        return switch (game) {
            case 1 -> 200 + player * 20;
            case 3 -> 20 + player * 3;
            case 4 -> 3 + player;
            case 5 -> 5 + player;
            default -> 0;
        };
    }

    static void clickMiniButton(NetworkMiniGamePanel mini, int... path) throws Exception {
        edt(() -> {
            java.awt.Container current = (JPanel) field(NetworkMiniGamePanel.class, "buttons").get(mini);
            for (int i = 0; i < path.length - 1; i++) current = (java.awt.Container) current.getComponent(path[i]);
            ((JButton) current.getComponent(path[path.length - 1])).doClick();
            return null;
        });
    }

    static void playMiniGame(NetworkMiniGamePanel mini, int gameId) throws Exception {
        if (gameId == 1) {
            waitFor(() -> (boolean) edt(() -> {
                JPanel buttons = (JPanel) field(NetworkMiniGamePanel.class, "buttons").get(mini);
                return buttons.getComponentCount() > 0;
            }), "reaction GO button");
            long shown = (long) edt(() -> field(NetworkMiniGamePanel.class, "goTime").get(mini));
            if (shown == 0) throw new AssertionError("Missing local GO timestamp");
            Thread.sleep(200);
            clickMiniButton(mini, 0);
            long reaction = (System.nanoTime() - shown) / 1_000_000;
            System.out.println("Local GO to click observed within " + reaction + " ms");
        } else if (gameId == 3) {
            waitFor(() -> (boolean) edt(() -> {
                JPanel buttons = (JPanel) field(NetworkMiniGamePanel.class, "buttons").get(mini);
                return buttons.getComponentCount() > 0;
            }), "book button");
            for (int i = 0; i < 65; i++) clickMiniButton(mini, 0);
            if ((int) edt(() -> field(NetworkMiniGamePanel.class, "clicks").get(mini)) != 65)
                throw new AssertionError("Book count stopped before 65");
            waitFor(() -> (boolean) edt(() -> field(NetworkMiniGamePanel.class, "submitted").get(mini)), "book score");
        } else if (gameId == 4) {
            waitFor(() -> (boolean) edt(() -> {
                JPanel buttons = (JPanel) field(NetworkMiniGamePanel.class, "buttons").get(mini);
                return buttons.getComponentCount() == 3;
            }), "key puzzle buttons");
            int[] answers = (int[]) field(NetworkMiniGamePanel.class, "keyAnswers").get(mini);
            for (int room = 0; room < 3; room++) {
                clickMiniButton(mini, 0, room);
                clickMiniButton(mini, 1, answers[room]);
                clickMiniButton(mini, 2);
            }
        } else if (gameId == 5) {
            long start = (long) edt(() -> field(NetworkMiniGamePanel.class, "rhythmStart").get(mini));
            for (CampusRhythmGame.Note note : CampusRhythmGame.makeChart()) {
                if (note.lane() != 3) continue;
                long due = start + note.time() * 1_000_000L;
                while (System.nanoTime() < due) Thread.sleep(5);
                edt(() -> {
                    mini.getActionMap().get("rhythm-hit").actionPerformed(
                        new ActionEvent(mini, ActionEvent.ACTION_PERFORMED, "SPACE"));
                    mini.getActionMap().get("rhythm-release").actionPerformed(
                        new ActionEvent(mini, ActionEvent.ACTION_PERFORMED, "SPACE"));
                    return null;
                });
            }
            waitFor(() -> (boolean) edt(() -> field(NetworkMiniGamePanel.class, "submitted").get(mini)), "rhythm score");
        }
    }
}
