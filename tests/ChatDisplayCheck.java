import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import javax.swing.JFrame;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;

public class ChatDisplayCheck {
    public static void main(String[] args) throws Exception {
        Class<?> type = GameClient.class;
        Constructor<?> constructor = type.getDeclaredConstructor();
        constructor.setAccessible(true);
        Method showMessage = type.getDeclaredMethod("showMessage", String.class);
        showMessage.setAccessible(true);
        Field messages = type.getDeclaredField("messages");
        messages.setAccessible(true);

        SwingUtilities.invokeAndWait(() -> {
            JFrame client = null;
            try {
                client = (JFrame) constructor.newInstance();
                for (String line : new String[] { "WELCOME 1", "NAME 2 Alice", "MOVE 2 5",
                        "STATUS 2 50 0", "CHAT 2 안녕 하세요", "CHAT 1 반가워요" }) {
                    showMessage.invoke(client, line);
                }
                String displayed = ((JTextArea) messages.get(client)).getText();
                if (!displayed.equals("Alice: 안녕 하세요\n1번 플레이어: 반가워요\n"))
                    throw new AssertionError("Unexpected chat content: " + displayed);
                System.out.println("CHAT DISPLAY OK");
            } catch (Exception error) {
                throw new RuntimeException(error);
            } finally {
                if (client != null) client.dispose();
            }
        });
    }
}
