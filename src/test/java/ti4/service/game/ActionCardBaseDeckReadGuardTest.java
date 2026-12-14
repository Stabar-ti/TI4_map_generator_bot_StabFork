package ti4.service.game;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * A game's action card deck is its base deck plus its deck recipe. Code that reads the base deck JSON
 * directly ignores the recipe, so it must go through Game.getActionCardDeckModel() instead.
 */
class ActionCardBaseDeckReadGuardTest {

    private static final Pattern BASE_DECK_READ =
            Pattern.compile("getDecks?\\((?:\\)\\.get\\()?(?:game\\.)?getAcDeckID\\(\\)\\)");
    // Game builds the effective deck from the base; DeckRecipeService needs the base to compute edits;
    // TestBedDeckRecipes hands the base to Game.resetActionCardDeck, which applies the recipe itself.
    private static final Set<String> ALLOWED = Set.of("Game.java", "DeckRecipeService.java", "TestBedDeckRecipes.java");

    @Test
    void productionCodeReadsTheEffectiveActionCardDeck() throws IOException {
        List<String> offenders;
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            offenders = files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !ALLOWED.contains(path.getFileName().toString()))
                    .filter(ActionCardBaseDeckReadGuardTest::readsBaseDeck)
                    .map(Path::toString)
                    .toList();
        }
        assertThat(offenders).as("use game.getActionCardDeckModel()").isEmpty();
    }

    private static boolean readsBaseDeck(Path path) {
        try {
            return BASE_DECK_READ.matcher(Files.readString(path)).find();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
