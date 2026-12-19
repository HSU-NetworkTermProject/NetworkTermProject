import java.awt.Image;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.swing.ImageIcon;

final class MiniGameArt {
    private static final Map<String, ImageIcon> ICONS = new HashMap<>();

    private MiniGameArt() {}

    static ImageIcon icon(String name, int size) {
        return ICONS.computeIfAbsent(name + "@" + size, ignored -> {
            try {
                var image = ImageIO.read(Path.of("assets", name + ".png").toFile());
                return new ImageIcon(image.getScaledInstance(size, size, Image.SCALE_SMOOTH));
            } catch (IOException exception) {
                System.err.println("Could not load minigame art: " + name);
                return new ImageIcon();
            }
        });
    }
}
