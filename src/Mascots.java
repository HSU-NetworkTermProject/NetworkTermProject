import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import javax.swing.Icon;

final class Mascots {
    private record Sprite(BufferedImage image, int footX) {}
    private static final String[] NAMES = {
        "캐릭터 선택", "초록 마스코트", "HSU 고양이", "남색 후드", "닭 듀오"
    };
    private static final Sprite[] SPRITES = new Sprite[NAMES.length];

    private Mascots() {}

    static String[] names() { return NAMES.clone(); }

    static void preload() {
        // Class initialization loads the atlas once, before the client starts the EDT.
    }

    static {
        try {
            BufferedImage atlas = ImageIO.read(Path.of("assets/ui/mascot-atlas.png").toFile());
            if (atlas == null) throw new IOException("Unreadable mascot atlas");
            SPRITES[1] = extract(atlas, 182, 185, 504, 505, 381);
            SPRITES[2] = extract(atlas, 716, 30, 1086, 513, 899);
            SPRITES[3] = extract(atlas, 130, 549, 531, 1107, 330);
            SPRITES[4] = extract(atlas, 610, 583, 1201, 1105, 929);
        } catch (IOException | RuntimeException error) {
            System.err.println("Mascot load failed: " + error.getMessage());
        }
    }

    private static Sprite extract(BufferedImage atlas, int left, int top, int right, int footY, int footX) {
        BufferedImage piece = new BufferedImage(right - left, footY - top + 1, BufferedImage.TYPE_INT_ARGB);
        int firstX = piece.getWidth(), firstY = piece.getHeight(), lastX = 0;
        for (int y = 0; y < piece.getHeight(); y++) {
            for (int x = 0; x < piece.getWidth(); x++) {
                int pixel = atlas.getRGB(left + x, top + y);
                // The original ground shadow is translucent. Keep the opaque character and soften its edge.
                int alpha = Math.min(255, Math.max(0, ((pixel >>> 24) - 216) * 9));
                if (alpha == 0) continue;
                piece.setRGB(x, y, (alpha << 24) | (pixel & 0xffffff));
                firstX = Math.min(firstX, x);
                firstY = Math.min(firstY, y);
                lastX = Math.max(lastX, x);
            }
        }
        if (firstX > lastX) throw new IllegalArgumentException("Empty mascot crop");
        return new Sprite(piece.getSubimage(firstX, firstY, lastX - firstX + 1,
            piece.getHeight() - firstY), footX - left - firstX);
    }

    private static Sprite sprite(int character) {
        return character > 0 && character < SPRITES.length ? SPRITES[character] : null;
    }

    static Icon icon(int character, int size) {
        if (sprite(character) == null) return null;
        return new Icon() {
            @Override public int getIconWidth() { return size; }
            @Override public int getIconHeight() { return size; }
            @Override public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D copy = (Graphics2D) g.create();
                Sprite sprite = sprite(character);
                double scale = Math.min((size - 2.0) / sprite.image().getHeight(),
                    (size - 2.0) / sprite.image().getWidth());
                double center = (sprite.footX() - sprite.image().getWidth() / 2.0) * scale;
                draw(copy, character, x + size / 2.0 + center, y + size - 1, size - 2, size - 2, 0);
                copy.dispose();
            }
        };
    }

    static boolean draw(Graphics2D g, int character, double x, double footY,
                        double maxHeight, double maxWidth, double squash) {
        Sprite sprite = sprite(character);
        if (sprite == null) return false;
        var image = sprite.image();
        double scale = Math.min(maxHeight / image.getHeight(), maxWidth / image.getWidth());
        int width = Math.max(1, (int) Math.round(image.getWidth() * scale * (1 + squash / 2)));
        int height = Math.max(1, (int) Math.round(image.getHeight() * scale * (1 - squash)));
        int left = (int) Math.round(x - sprite.footX() * width / image.getWidth());
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(image, left, (int) Math.round(footY) - height, width, height, null);
        return true;
    }
}
