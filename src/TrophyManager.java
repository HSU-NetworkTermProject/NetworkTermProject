import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Keeps one active trophy on a BLUE candidate until a player collects it. */
public final class TrophyManager {
    private final List<Integer> candidates;
    private final Random random;
    private Integer activeTileId;

    public TrophyManager(Path configPath, Random random) throws Exception {
        this.random = random;
        candidates = new ArrayList<>();
        List<String> rows = Files.readAllLines(configPath);
        for (int i = 1; i < rows.size(); i++) {
            String[] field = rows.get(i).replace("\"", "").split(",", -1);
            if (field.length != 4) throw new IllegalArgumentException("Invalid tile row: " + (i + 1));
            if (Boolean.parseBoolean(field[3])) {
                if (!field[1].equals("BLUE")) {
                    throw new IllegalArgumentException("Trophy candidate must be BLUE: " + field[0]);
                }
                candidates.add(Integer.parseInt(field[0]));
            }
        }
    }

    /** Call when a new trophy should appear. Repeated calls keep the current tile. */
    public synchronized Integer activateIfNeeded() {
        if (activeTileId == null && !candidates.isEmpty()) {
            activeTileId = candidates.get(random.nextInt(candidates.size()));
        }
        return activeTileId;
    }

    public synchronized Integer activeTileId() { return activeTileId; }

    /** Move the active trophy to a different eligible tile. */
    public synchronized Integer relocate() {
        if (candidates.size() < 2) return activeTileId;
        Integer previous = activateIfNeeded();
        int index = random.nextInt(candidates.size() - 1);
        Integer next = candidates.get(index);
        if (next.equals(previous)) next = candidates.get(candidates.size() - 1);
        activeTileId = next;
        return activeTileId;
    }

    public synchronized void reset() { activeTileId = null; }

    /** Returns true only for the player who landed on the active trophy tile. */
    public synchronized boolean collectAt(int tileId) {
        if (activeTileId == null || activeTileId != tileId) return false;
        activeTileId = null;
        return true;
    }
}
