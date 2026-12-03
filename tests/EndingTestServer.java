import java.lang.reflect.*;
import java.security.SecureRandom;
public class EndingTestServer {
    public static void main(String[] args) throws Exception {
        GameServer server = new GameServer();
        Field random = GameServer.class.getDeclaredField("random");
        random.setAccessible(true);
        random.set(server, new SecureRandom() {
            @Override public int nextInt(int bound) { return bound == 6 ? 5 : 0; }
        });
        Method run = GameServer.class.getDeclaredMethod("run", int.class);
        run.setAccessible(true);
        run.invoke(server, 5002);
        Thread.currentThread().join();
    }
}
