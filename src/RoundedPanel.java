
import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

public class RoundedPanel extends JPanel {
    private final int radius;
    private Color fill;
    private Color stroke = Theme.LINE;

    public RoundedPanel() {
        this(18, Theme.PAPER);
    }

    public RoundedPanel(int radius, Color fill) {
        this.radius = radius;
        this.fill = fill;
        setOpaque(false);
    }

    public void setFill(Color fill) {
        this.fill = fill;
        repaint();
    }

    public void setStroke(Color stroke) {
        this.stroke = stroke;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(fill);
        g.fillRoundRect(1, 1, getWidth() - 3, getHeight() - 3, radius, radius);
        g.setColor(stroke);
        g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, radius, radius);
        g.dispose();
        super.paintComponent(graphics);
    }
}
