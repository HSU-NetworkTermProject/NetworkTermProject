import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;

final class EventCardPanel extends JPanel {
    EventCardPanel(EventDeck.Card card, String playerName, boolean activePlayer, Runnable confirm) {
        setLayout(new BorderLayout(8, 10));
        setPreferredSize(new Dimension(480, 196));
        setBackground(new Color(250, 248, 239));
        setBorder(javax.swing.BorderFactory.createCompoundBorder(
            javax.swing.BorderFactory.createLineBorder(new Color(75, 94, 115), 3),
            javax.swing.BorderFactory.createEmptyBorder(12, 16, 12, 16)));

        JLabel title = new JLabel("이벤트 카드 · " + card.title(), JLabel.CENTER);
        title.setFont(Theme.BOLD);
        title.setForeground(Theme.INK);
        JTextArea description = new JTextArea(card.description());
        description.setEditable(false);
        description.setLineWrap(true);
        description.setWrapStyleWord(true);
        description.setOpaque(false);
        description.setFont(Theme.BODY);
        description.setForeground(Theme.INK);
        javax.swing.JScrollPane details = new javax.swing.JScrollPane(description);
        details.setBorder(null);
        details.setOpaque(false);
        details.getViewport().setOpaque(false);

        String effect = switch (card.effect()) {
            case "COIN" -> card.value() >= 0 ? "+" + card.value() + "코인"
                : "최대 " + -card.value() + "코인 차감";
            case "MOVE_TO_FESTIVAL" -> "축제 칸으로 이동";
            case "MOVE_TO_TROPHY" -> "현재 트로피 칸으로 이동";
            case "RELOCATE_TROPHY" -> "트로피 위치 변경";
            default -> "";
        };
        JLabel result = new JLabel(effect, JLabel.CENTER);
        result.setFont(result.getFont().deriveFont(Font.BOLD, 20f));
        JPanel footer = new JPanel(new BorderLayout(0, 6));
        footer.setOpaque(false);
        footer.add(result, BorderLayout.NORTH);
        if (activePlayer) {
            ActionButton button = new ActionButton("확인");
            button.addActionListener(event -> {
                button.setEnabled(false);
                confirm.run();
            });
            footer.add(button, BorderLayout.SOUTH);
        } else {
            footer.add(new JLabel(playerName + "님의 확인을 기다리는 중", JLabel.CENTER),
                BorderLayout.SOUTH);
        }
        add(title, BorderLayout.NORTH);
        add(details, BorderLayout.CENTER);
        add(footer, BorderLayout.SOUTH);
    }
}
