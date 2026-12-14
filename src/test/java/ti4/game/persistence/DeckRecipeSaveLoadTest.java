package ti4.game.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import ti4.game.Game;
import ti4.helpers.Constants;
import ti4.model.DeckRecipe;
import ti4.testUtils.BaseTi4Test;

class DeckRecipeSaveLoadTest extends BaseTi4Test {

    @Test
    void recipeSurvivesSaveAndLoad() {
        try (var harness = TestGameHarness.forDefaultMap()) {
            Game game = harness.load();
            DeckRecipe recipe = new DeckRecipe();
            recipe.getAddDecks().add("action_cards_ds");
            recipe.getRemoveCards().add("sabo1");
            recipe.getCopies().put("assassin", 2);
            game.setDeckRecipe(Constants.AC_DECK, recipe);
            GameSaveService.save(game, "test");

            Game reloaded = harness.load();

            assertThat(reloaded.getDeckRecipe(Constants.AC_DECK)).isEqualTo(recipe);
        }
    }

    @Test
    void unreadableRecipeLineStillLoadsAndIsWrittenBackUnchanged() {
        try (var harness = TestGameHarness.forDefaultMap()) {
            Game game = harness.load();
            game.setDeckRecipesJson("{not json");
            GameSaveService.save(game, "test");

            Game reloaded = harness.load();

            assertThat(reloaded).isNotNull();
            assertThat(reloaded.getDeckRecipe(Constants.AC_DECK)).isNull();
            // An unreadable recipe must never pass as an official deck.
            assertThat(reloaded.deckRecipesCountAsOfficial()).isFalse();
            GameSaveService.save(reloaded, "test");
            assertThat(harness.load().getDeckRecipesJson()).isEqualTo("{not json");
        }
    }

    // A hand-edited save can hold a null recipe next to a real one; the official checks must not throw.
    @Test
    void nullRecipeEntryDoesNotBreakTheOfficialChecks() {
        Game game = new Game();
        game.setDeckRecipesJson("{\"recipes\":{\"so_deck\":null,\"ac_deck\":{\"addCards\":[\"secured_trove\"]}}}");

        assertThat(game.deckRecipesCountAsOfficial()).isFalse();
        assertThat(game.hasDeckRecipeAdditionsOrCopies()).isTrue();
    }

    @Test
    void gameWithoutRecipeWritesNoLine() {
        try (var harness = TestGameHarness.forDefaultMap()) {
            Game game = harness.load();
            GameSaveService.save(game, "test");

            assertThat(harness.load().getDeckRecipesJson()).isNull();
        }
    }
}
