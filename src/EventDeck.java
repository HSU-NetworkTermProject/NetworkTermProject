import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

final class EventDeck {
    record Card(int id, String title, String description, String effect, int value) {}

    private final List<Card> cards = new ArrayList<>();
    private final Map<Integer, Card> byId = new HashMap<>();
    private final Set<Integer> eventTiles = new HashSet<>();

    EventDeck(Path cardsPath, Path tilesPath) throws Exception {
        List<String> cardRows = Files.readAllLines(cardsPath);
        for (int i = 1; i < cardRows.size(); i++) {
            String[] values = cardRows.get(i).split(",", -1);
            if (values.length != 7) throw new IllegalArgumentException("Invalid event card row: " + (i + 1));
            Card card = new Card(Integer.parseInt(values[0]), values[3], values[4],
                values[5], Integer.parseInt(values[6]));
            if (!Set.of("COIN", "MOVE_TO_FESTIVAL", "MOVE_TO_TROPHY", "RELOCATE_TROPHY")
                    .contains(card.effect()) || byId.put(card.id(), card) != null) {
                throw new IllegalArgumentException("Invalid event card: " + card.id());
            }
            cards.add(card);
        }
        if (cards.isEmpty()) throw new IllegalArgumentException("No event cards");
        List<String> tileRows = Files.readAllLines(tilesPath);
        for (int i = 1; i < tileRows.size(); i++) {
            String[] values = tileRows.get(i).replace("\"", "").split(",", -1);
            if (values.length != 4) throw new IllegalArgumentException("Invalid board tile row: " + (i + 1));
            if (values[2].equals("EVENT")) eventTiles.add(Integer.parseInt(values[0]));
        }
    }

    Card draw(Random random) { return cards.get(random.nextInt(cards.size())); }
    Card get(int id) { return byId.get(id); }
    boolean isEventTile(int tileId) { return eventTiles.contains(tileId); }
}
