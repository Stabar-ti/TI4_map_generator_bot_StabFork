package ti4.game.persistence.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import ti4.game.Game;
import ti4.helpers.Constants;
import ti4.model.DeckRecipe;
import ti4.model.Mapper;
import ti4.testUtils.BaseTi4Test;

class KeepOldActionCardDeckVersionTest extends BaseTi4Test {

    // Simulates a deck JSON edit (secured_trove added, sabo4 dropped): a running game keeps the old
    // composition through its recipe, and a game on another base deck is left alone.
    @Test
    void runningGameKeepsTheOldCompositionThroughItsRecipe() {
        Game game = new Game();
        game.resetActionCardDeck(Mapper.getDeck("action_cards_te"));

        boolean changed = MigrationHelper.keepOldActionCardDeckVersion(
                game, "action_cards_te", List.of("secured_trove"), List.of("sabo4"));

        assertThat(changed).isTrue();
        DeckRecipe recipe = game.getDeckRecipe(Constants.AC_DECK);
        assertThat(recipe.getRemoveCards()).containsExactly("secured_trove");
        assertThat(recipe.getAddCards()).containsExactly("sabo4");
        assertThat(MigrationHelper.keepOldActionCardDeckVersion(
                        game, "action_cards_te", List.of("secured_trove"), List.of("sabo4")))
                .as("running twice changes nothing")
                .isFalse();

        Game other = new Game();
        other.resetActionCardDeck(Mapper.getDeck("action_cards_pok"));
        assertThat(MigrationHelper.keepOldActionCardDeckVersion(
                        other, "action_cards_te", List.of("secured_trove"), List.of("sabo4")))
                .isFalse();
        assertThat(other.getDeckRecipe(Constants.AC_DECK)).isNull();
    }

    // A deck pulled in through addDecks changes too. Cards the base deck still holds are left alone:
    // abs is in PoK, so adding it to DS changes nothing; secured_trove leaves DS but PoK lacks it.
    @Test
    void anAddedDeckKeepsItsOldCompositionToo() {
        Game game = new Game();
        game.resetActionCardDeck(Mapper.getDeck("action_cards_pok"));
        DeckRecipe recipe = new DeckRecipe();
        recipe.getAddDecks().add("action_cards_ds");
        game.setDeckRecipe(Constants.AC_DECK, recipe);

        assertThat(MigrationHelper.keepOldActionCardDeckVersion(
                        game, "action_cards_ds", List.of("abs", "brand_new_card"), List.of("secured_trove")))
                .isTrue();
        DeckRecipe migrated = game.getDeckRecipe(Constants.AC_DECK);
        assertThat(migrated.getRemoveCards()).containsExactly("brand_new_card");
        assertThat(migrated.getAddCards()).containsExactly("secured_trove");
    }

    // A card picked into the recipe from a deck the game doesn't use is still renamed.
    @Test
    void renamingReachesCardsPickedIntoTheRecipe() {
        Game game = new Game();
        game.resetActionCardDeck(Mapper.getDeck("action_cards_pok"));
        DeckRecipe recipe = new DeckRecipe();
        recipe.getAddCards().add("secured_trove");
        game.setDeckRecipe(Constants.AC_DECK, recipe);

        assertThat(MigrationHelper.replaceActionCards(
                        game, List.of("action_cards_ds"), Map.of("secured_trove", "secured_trove_v2")))
                .isTrue();
        assertThat(game.getDeckRecipe(Constants.AC_DECK).getAddCards()).containsExactly("secured_trove_v2");
    }

    // A card the game already added or removed on purpose stays as the game chose.
    @Test
    void choicesAlreadyInTheRecipeWin() {
        Game game = new Game();
        game.resetActionCardDeck(Mapper.getDeck("action_cards_te"));
        DeckRecipe recipe = new DeckRecipe();
        recipe.getAddCards().add("secured_trove");
        recipe.getRemoveCards().add("sabo4");
        game.setDeckRecipe(Constants.AC_DECK, recipe);

        assertThat(MigrationHelper.keepOldActionCardDeckVersion(
                        game, "action_cards_te", List.of("secured_trove"), List.of("sabo4")))
                .isFalse();
    }
}
