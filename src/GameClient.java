import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

public class GameClient extends JFrame {
    private final JTextField hostField = new JTextField("localhost", 12);
    private final JTextField portField = new JTextField("5000", 5);
    private final JTextField nameField = new JTextField(10);
    private final JComboBox<Integer> characterBox = new JComboBox<>(new Integer[] {1, 2, 3, 4});
    private final JButton connectButton = new JButton("접속");
    private final JButton readyButton = new JButton("준비");
    private final JButton rollButton = new JButton("주사위");
    private final JTextArea messages = new JTextArea(18, 45);
    private final JTextField chatField = new JTextField(32);
    private final JButton chatButton = new JButton("보내기");
    private Socket socket;
    private DataOutputStream out;
    private int myId;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new GameClient().setVisible(true));
    }

    private GameClient() {
        setTitle("공강파티 클라이언트");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout());
        JPanel top = new JPanel(new FlowLayout());
        top.add(new JLabel("서버"));
        top.add(hostField);
        top.add(new JLabel("포트"));
        top.add(portField);
        top.add(new JLabel("이름"));
        top.add(nameField);
        top.add(new JLabel("캐릭터"));
        top.add(characterBox);
        top.add(connectButton);
        top.add(readyButton);
        top.add(rollButton);
        add(top, BorderLayout.NORTH);

        messages.setEditable(false);
        add(new JScrollPane(messages), BorderLayout.CENTER);
        JPanel bottom = new JPanel(new FlowLayout());
        bottom.add(chatField);
        bottom.add(chatButton);
        add(bottom, BorderLayout.SOUTH);

        readyButton.setEnabled(false);
        rollButton.setEnabled(false);
        chatButton.setEnabled(false);
        connectButton.addActionListener(e -> connect());
        readyButton.addActionListener(e -> send("READY"));
        rollButton.addActionListener(e -> {
            send("ROLL");
            rollButton.setEnabled(false);
        });
        chatField.addActionListener(e -> sendChat());
        chatButton.addActionListener(e -> sendChat());
        pack();
        setLocationRelativeTo(null);
    }

    private void connect() {
        String host = hostField.getText().trim();
        String name = nameField.getText().trim();
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
            if (port < 1 || port > 65535) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this, "포트는 1~65535 사이의 숫자로 입력하세요.");
            return;
        }
        if (host.isEmpty() || name.isEmpty() || name.matches(".*\\s.*")) {
            JOptionPane.showMessageDialog(this, "서버 주소와 공백 없는 이름을 입력하세요.");
            return;
        }
        int character = (Integer) characterBox.getSelectedItem();
        connectButton.setEnabled(false);
        new Thread(() -> receive(host, port, name, character), "server-reader").start();
    }

    private void receive(String host, int port, String name, int character) {
        try (Socket connection = new Socket(host, port);
             DataInputStream in = new DataInputStream(connection.getInputStream());
             DataOutputStream writer = new DataOutputStream(connection.getOutputStream())) {
            SwingUtilities.invokeLater(() -> {
                socket = connection;
                out = writer;
                readyButton.setEnabled(true);
                chatButton.setEnabled(true);
                hostField.setEnabled(false);
                portField.setEnabled(false);
                nameField.setEnabled(false);
                characterBox.setEnabled(false);
            });
            writer.writeUTF("NAME " + name);
            writer.writeUTF("CHAR " + character);
            writer.flush();
            while (true) {
                String message = in.readUTF();
                SwingUtilities.invokeLater(() -> showMessage(message));
            }
        } catch (IOException e) {
            SwingUtilities.invokeLater(() -> messages.append("연결 오류: " + e.getMessage() + "\n"));
        } finally {
            SwingUtilities.invokeLater(() -> {
                socket = null;
                out = null;
                myId = 0;
                connectButton.setEnabled(true);
                readyButton.setEnabled(false);
                rollButton.setEnabled(false);
                chatButton.setEnabled(false);
                hostField.setEnabled(true);
                portField.setEnabled(true);
                nameField.setEnabled(true);
                characterBox.setEnabled(true);
                messages.append("서버 연결 종료\n");
            });
        }
    }

    private void showMessage(String message) {
        messages.append(message + "\n");
        if (message.startsWith("WELCOME ")) myId = Integer.parseInt(message.substring(8));
        if (message.startsWith("TURN ")) {
            String[] parts = message.split(" ");
            rollButton.setEnabled(Integer.parseInt(parts[2]) == myId);
        }
        if (message.startsWith("START ")) readyButton.setEnabled(false);
        if (message.equals("END") || message.startsWith("STOP ")) {
            rollButton.setEnabled(false);
            readyButton.setEnabled(true);
        }
        messages.setCaretPosition(messages.getDocument().getLength());
    }

    private void sendChat() {
        String chat = chatField.getText().trim();
        if (!chat.isEmpty()) {
            send("CHAT " + chat);
            chatField.setText("");
        }
    }

    private void send(String message) {
        if (out != null && socket != null && !socket.isClosed()) {
            try {
                out.writeUTF(message);
                out.flush();
            } catch (IOException e) {
                messages.append("전송 오류: " + e.getMessage() + "\n");
            }
        }
    }
}
