import java.nio.file.Path;
import java.util.Random;

public class EventRulesCheck {
    public static void main(String[] args) throws Exception {
        Path tiles = Path.of("assets/board/board_tiles_preset.csv");
        EventDeck deck = new EventDeck(Path.of("assets/board/event_cards.csv"), tiles);
        assert deck.isEventTile(1) && !deck.isEventTile(2);
        assert deck.get(11).effect().equals("MOVE_TO_FESTIVAL") && deck.get(11).value() == 30;
        assert deck.get(12).effect().equals("MOVE_TO_TROPHY");
        assert deck.get(14).effect().equals("RELOCATE_TROPHY");

        TrophyManager trophies = new TrophyManager(tiles, new Random(0));
        int before = trophies.activateIfNeeded();
        int after = trophies.relocate();
        assert before != after;
    }
}
