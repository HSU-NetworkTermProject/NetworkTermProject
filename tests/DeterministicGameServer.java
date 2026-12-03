import java.lang.reflect.*;
import java.security.SecureRandom;
public class DeterministicGameServer {
    public static void main(String[] args) throws Exception {
        GameServer server = new GameServer();
        Field random = GameServer.class.getDeclaredField("random");
        random.setAccessible(true);
        random.set(server, new SecureRandom() {
            @Override public int nextInt(int bound) { return bound == 6 ? 5 : bound == 5 ? Integer.getInteger("mini", 1) - 1 : 0; }
        });
        Method run = GameServer.class.getDeclaredMethod("run", int.class);
        run.setAccessible(true);
        run.invoke(server, 5001);
        Thread.currentThread().join();
    }
}
