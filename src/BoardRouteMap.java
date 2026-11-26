import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The measured board graph. Festival holding has no ordinary route edge. */
public final class BoardRouteMap {
    private final Map<Integer, int[]> next = new HashMap<>();

    public BoardRouteMap(Path csv) throws Exception {
        List<String> rows = Files.readAllLines(csv);
        for (int i = 1; i < rows.size(); i++) {
            String[] field = rows.get(i).replace("\"", "").split(",", -1);
            if (field.length != 6) throw new IllegalArgumentException("Invalid route row: " + (i + 1));
            int id = Integer.parseInt(field[0]);
            String[] targets = field[5].isEmpty() ? new String[0] : field[5].split("\\|");
            int[] ids = new int[targets.length];
            for (int j = 0; j < targets.length; j++) ids[j] = Integer.parseInt(targets[j]);
            if (next.put(id, ids) != null) throw new IllegalArgumentException("Duplicate tile: " + id);
        }
        for (int[] targets : next.values()) {
            for (int target : targets) if (!next.containsKey(target)) {
                throw new IllegalArgumentException("Unknown route target: " + target);
            }
        }
    }

    public int[] next(int tileId) {
        int[] targets = next.get(tileId);
        if (targets == null) throw new IllegalArgumentException("Unknown tile: " + tileId);
        return targets.clone();
    }
}
