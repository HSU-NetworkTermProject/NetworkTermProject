
import javax.swing.JButton;
import javax.swing.border.EmptyBorder;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;

public class ActionButton extends JButton {
    public ActionButton(String text) {
        this(text, Theme.BLUE, Color.WHITE);
    }

    public ActionButton(String text, Color background, Color foreground) {
        super(text);
        setFont(Theme.BOLD);
        setForeground(foreground);
        setBackground(background);
        setFocusPainted(false);
        setBorder(new EmptyBorder(10, 18, 10, 18));
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setOpaque(true);
        setPreferredSize(new Dimension(Math.max(110, getPreferredSize().width), 42));
    }
}
