import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.util.HashMap;
import java.util.Map;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.DefaultListCellRenderer;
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
    private final JTextField roomCodeField = new JTextField(3);
    private final JTextField nameField = new JTextField(10);
    private final JComboBox<String> characterBox = new JComboBox<>(new String[] {
        "캐릭터 선택", "상찌", "한성냥이", "상상부기", "꼬꼬&꾸꾸"
    });
    private final JButton createButton = new JButton("방 만들기");
    private final JButton joinButton = new JButton("방 참가하기");
    private final JButton readyButton = new JButton("준비");
    private final JButton leaveButton = new JButton("방 나가기");
    private final JButton rollButton = new JButton("주사위");
    private final JTextArea messages = new JTextArea(18, 45);
    private final JTextField chatField = new JTextField(32);
    private final JButton chatButton = new JButton("보내기");
    private final CardLayout topLayout = new CardLayout();
    private final JPanel topCards = new JPanel(topLayout);
    private final JLabel roomLabel = new JLabel("방 코드 확인 중");

    private Socket socket;
    private DataOutputStream out;
    private int myId;
    private int lastCharacterChoice;
    private int confirmedCharacter;
    private boolean suppressCharacterEvents;
    private final Map<Integer, Integer> chosenCharacters = new HashMap<>();
    private volatile boolean leavingRoom;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new GameClient().setVisible(true));
    }

    private GameClient() {
        setTitle("공강파티 클라이언트");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout());

        JPanel entrance = new JPanel(new FlowLayout());
        entrance.add(new JLabel("서버"));
        entrance.add(hostField);
        entrance.add(new JLabel("포트"));
        entrance.add(portField);
        entrance.add(new JLabel("방 코드"));
        entrance.add(roomCodeField);
        entrance.add(new JLabel("이름"));
        entrance.add(nameField);
        entrance.add(createButton);
        entrance.add(joinButton);

        JPanel lobby = new JPanel(new FlowLayout());
        lobby.add(roomLabel);
        lobby.add(new JLabel("캐릭터"));
        lobby.add(characterBox);
        lobby.add(readyButton);
        lobby.add(leaveButton);
        lobby.add(rollButton);

        topCards.add(entrance, "entrance");
        topCards.add(lobby, "lobby");
        add(topCards, BorderLayout.NORTH);

        messages.setEditable(false);
        add(new JScrollPane(messages), BorderLayout.CENTER);
        JPanel bottom = new JPanel(new FlowLayout());
        bottom.add(chatField);
        bottom.add(chatButton);
        add(bottom, BorderLayout.SOUTH);

        readyButton.setEnabled(false);
        rollButton.setVisible(false);
        rollButton.setEnabled(false);
        chatButton.setEnabled(false);

        createButton.addActionListener(e -> connect(true));
        joinButton.addActionListener(e -> connect(false));
        characterBox.setRenderer((list, value, index, selected, focused) -> {
            JLabel label = (JLabel) new DefaultListCellRenderer()
                .getListCellRendererComponent(list, value, index, selected, focused);
            int character = index < 0 ? characterBox.getSelectedIndex() : index;
            if (character > 0 && takenByOther(character)) {
                label.setForeground(Color.GRAY);
                label.setText(value + " (선택 불가)");
            }
            return label;
        });

        characterBox.addActionListener(e -> {
            if (suppressCharacterEvents) return;
            int choice = characterBox.getSelectedIndex();
            if (takenByOther(choice) || (choice == 0 && lastCharacterChoice > 0)) {
                suppressCharacterEvents = true;
                characterBox.setSelectedIndex(lastCharacterChoice);
                suppressCharacterEvents = false;
            } else if (out != null && choice > 0) {
                lastCharacterChoice = choice;
                readyButton.setEnabled(false);
                send("CHAR " + choice);
            }
        });
        readyButton.addActionListener(e -> send("READY"));
        leaveButton.addActionListener(e -> leaveRoom());
        rollButton.addActionListener(e -> {
            send("ROLL");
            rollButton.setEnabled(false);
        });
        chatField.addActionListener(e -> sendChat());
        chatButton.addActionListener(e -> sendChat());

        pack();
        setLocationRelativeTo(null);
    }

    private void connect(boolean createRoom) {
        String host = hostField.getText().trim();
        String roomCode = roomCodeField.getText().trim();
        String name = nameField.getText().trim();

        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
            if (port < 1 || port > 65535) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this, "포트는 1~65535 사이의 숫자로 입력하세요.");
            return;
        }

        if (host.isEmpty() || (!createRoom && !roomCode.matches("[1-9]\\d{2}")) || name.isEmpty() || name.matches(".*\\s.*")) {
            JOptionPane.showMessageDialog(this, "서버 주소와 공백 없는 이름을 입력하세요. 방 참가에는 3자리 코드도 필요합니다.");
            return;
        }

        createButton.setEnabled(false);
        joinButton.setEnabled(false);
        leavingRoom = false;
        new Thread(() -> receive(host, port, roomCode, name, createRoom), "server-reader").start();
    }

    private void receive(String host, int port, String roomCode, String name, boolean createRoom) {
        try (Socket connection = new Socket(host, port);
             DataInputStream in = new DataInputStream(connection.getInputStream());
             DataOutputStream writer = new DataOutputStream(connection.getOutputStream())) {
            writer.writeUTF(createRoom ? "CREATE_ROOM" : "JOINROOM " + roomCode);
            writer.flush();

            String welcome = in.readUTF();
            if (!welcome.startsWith("WELCOME ")) {
                SwingUtilities.invokeLater(() -> showMessage(welcome));
                return;
            }

            SwingUtilities.invokeLater(() -> {
                socket = connection;
                out = writer;
                readyButton.setEnabled(false);
                chatButton.setEnabled(true);
                hostField.setEnabled(false);
                portField.setEnabled(false);
                roomCodeField.setEnabled(false);
                nameField.setEnabled(false);
                roomLabel.setText(createRoom ? "방 코드 발급 중" : "방 코드: " + roomCode);
                topLayout.show(topCards, "lobby");
                showMessage(welcome);
            });

            writer.writeUTF("NAME " + name);
            writer.flush();

            while (true) {
                String message = in.readUTF();
                SwingUtilities.invokeLater(() -> showMessage(message));
            }
        } catch (IOException e) {
            if (!leavingRoom) {
                SwingUtilities.invokeLater(() -> messages.append("연결 오류: " + e.getMessage() + "\n"));
            }
        } finally {
            SwingUtilities.invokeLater(() -> {
                socket = null;
                out = null;
                myId = 0;
                topLayout.show(topCards, "entrance");

                lastCharacterChoice = 0;
                confirmedCharacter = 0;
                chosenCharacters.clear();
                suppressCharacterEvents = true;
                characterBox.setSelectedIndex(0);
                suppressCharacterEvents = false;

                createButton.setEnabled(true);
                joinButton.setEnabled(true);
                leaveButton.setEnabled(true);
                readyButton.setEnabled(false);
                rollButton.setEnabled(false);
                chatButton.setEnabled(false);
                hostField.setEnabled(true);
                portField.setEnabled(true);
                roomCodeField.setEnabled(true);
                nameField.setEnabled(true);
                characterBox.setEnabled(true);

                messages.append(leavingRoom ? "방에서 나왔습니다.\n" : "서버 연결 종료\n");
                leavingRoom = false;
            });
        }
    }

    private void leaveRoom() {
        if (socket == null) return;
        leavingRoom = true;
        leaveButton.setEnabled(false);

        try {
            socket.close();
        } catch (IOException e) {
            messages.append("방 나가기 오류: " + e.getMessage() + "\n");
        }
    }

    private void showMessage(String message) {
        messages.append(message + "\n");

        updateLobby(message);
        updateGame(message);

        messages.setCaretPosition(messages.getDocument().getLength());
    }

    // 서버가 확정한 참가자 정보를 화면에 반영한다.
    private void updateLobby(String message) {
        if (message.startsWith("WELCOME ")) myId = Integer.parseInt(message.substring(8));

        if (message.startsWith("CHAR ")) {
            String[] parts = message.split(" ");
            if (parts.length == 3) {
                int playerId = Integer.parseInt(parts[1]);
                int character = Integer.parseInt(parts[2]);
                chosenCharacters.put(playerId, character);
                if (playerId == myId) confirmedCharacter = character;
                characterBox.repaint();
            }
        }

        if (message.startsWith("LEAVE ")) {
            chosenCharacters.remove(Integer.parseInt(message.substring(6)));
            characterBox.repaint();
        }

        if (message.startsWith("ROOM ")) {
            roomCodeField.setText(message.substring(5));
            roomLabel.setText("방 코드: " + message.substring(5));
            JOptionPane.showMessageDialog(this, "방 코드: " + message.substring(5) + "\n다른 참가자에게 알려주세요.");
        }

        if (message.startsWith("CHAR " + myId + " ")) readyButton.setEnabled(true);
        if (message.equals("READY " + myId)) readyButton.setEnabled(false);
        if (message.equals("UNREADY " + myId)) readyButton.setEnabled(characterBox.getSelectedIndex() > 0);

        if (message.equals("ERROR INVALID_CHARACTER")) {
            suppressCharacterEvents = true;
            characterBox.setSelectedIndex(confirmedCharacter);
            suppressCharacterEvents = false;
            lastCharacterChoice = confirmedCharacter;
            readyButton.setEnabled(confirmedCharacter > 0);
            JOptionPane.showMessageDialog(this, "이미 선택한 캐릭터입니다. 다른 캐릭터를 고르세요.");
        }
    }

    // 턴 안내와 게임 종료 메시지에 따라 조작 가능 여부를 바꾼다.
    private void updateGame(String message) {
        if (message.startsWith("TURN ")) {
            String[] parts = message.split(" ");
            rollButton.setEnabled(Integer.parseInt(parts[2]) == myId);
        }

        if (message.startsWith("START ")) {
            readyButton.setEnabled(false);
            rollButton.setVisible(true);
            characterBox.setEnabled(false);
        }

        if (message.equals("END") || message.startsWith("STOP ")) {
            rollButton.setEnabled(false);
            rollButton.setVisible(false);
            readyButton.setEnabled(characterBox.getSelectedIndex() > 0);
            characterBox.setEnabled(true);
        }
    }

    private boolean takenByOther(int character) {
        if (character == 0) return false;

        for (Map.Entry<Integer, Integer> entry : chosenCharacters.entrySet()) {
            if (entry.getKey() != myId && entry.getValue() == character) return true;
        }
        return false;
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
