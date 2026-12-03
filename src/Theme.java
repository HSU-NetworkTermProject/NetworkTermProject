import javax.swing.BorderFactory;
import javax.swing.border.Border;
import java.awt.Color;
import java.awt.Font;
import java.awt.GraphicsEnvironment;

public final class Theme {
    public static final Color INK = new Color(36, 54, 75);
    public static final Color MUTED = new Color(117, 131, 151);
    public static final Color CREAM = new Color(255, 250, 240);
    public static final Color PAPER = Color.WHITE;
    public static final Color BACKGROUND = new Color(245, 242, 232);
    public static final Color LINE = new Color(216, 223, 223);
    public static final Color BLUE = new Color(52, 120, 229);
    public static final Color BLUE_DARK = new Color(36, 92, 183);
    public static final Color YELLOW = new Color(245, 187, 36);
    public static final Color GREEN = new Color(50, 183, 108);
    public static final Color RED = new Color(236, 94, 88);
    public static final Color PURPLE = new Color(149, 104, 223);

    private static final String FONT_NAME = selectFont();
    public static final Font BODY = new Font(FONT_NAME, Font.PLAIN, 13);
    public static final Font SMALL = new Font(FONT_NAME, Font.PLAIN, 11);
    public static final Font BOLD = new Font(FONT_NAME, Font.BOLD, 13);
    public static final Font TITLE = new Font(FONT_NAME, Font.BOLD, 26);
    public static final Font DISPLAY = new Font(FONT_NAME, Font.BOLD, 38);

    private Theme() {}

    public static Border padding(int top, int left, int bottom, int right) {
        return BorderFactory.createEmptyBorder(top, left, bottom, right);
    }

    private static String selectFont() {
        String[] preferred = {"Pretendard", "Noto Sans CJK KR", "Noto Sans KR", "Malgun Gothic", "Dialog"};
        String[] installed = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
        for (String candidate : preferred) {
            for (String font : installed) {
                if (font.equalsIgnoreCase(candidate)) return font;
            }
        }
        return Font.DIALOG;
    }
}
