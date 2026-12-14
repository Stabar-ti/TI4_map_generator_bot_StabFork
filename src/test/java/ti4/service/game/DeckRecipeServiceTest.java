package ti4.service.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ti4.game.Game;
import ti4.game.Player;
import ti4.helpers.Constants;
import ti4.json.JsonMapperManager;
import ti4.model.DeckModel;
import ti4.model.Mapper;
import ti4.model.Source.ComponentSource;
import ti4.testUtils.BaseTi4Test;

class DeckRecipeServiceTest extends BaseTi4Test {

    private static final String USER_ID = "test-user-id";
    private static final int TE_SIZE = Mapper.getDeck("action_cards_te").getCardCount();

    private Game game;
    private Player player;

    @BeforeEach
    void setUp() {
        game = new Game();
        game.setName("deck-recipe-test");
        player = game.addPlayer(USER_ID, "winnu");
        game.resetActionCardDeck(Mapper.getDeck("action_cards_te"));
    }

    @Test
    void addingACardFromAnotherSetShufflesItInAndSurvivesAReset() {
        String dsCard = firstDsCardNotInTe();

        DeckRecipeService.addActionCard(game, dsCard);

        assertThat(game.getActionCards()).contains(dsCard).hasSize(TE_SIZE + 1);
        game.resetActionCardDeck(Mapper.getDeck("action_cards_te"));
        assertThat(game.getActionCards()).contains(dsCard);
        assertThat(game.getActionCardFullDeckSize()).isEqualTo(TE_SIZE + 1);
    }

    // A removed card kept in a hand is played later; the reshuffle must not bring it back.
    // Other discarded cards (blitz) still go back into the deck.
    @Test
    void reshuffleLeavesOutCardsTheRecipeRemoved() {
        game.getActionCards().remove("sabo1");
        player.setActionCard("sabo1");
        DeckRecipeService.removeActionCard(game, "sabo1");
        player.getActionCards().remove("sabo1");
        game.getActionCards().remove("blitz");
        game.getDiscardActionCards().put("sabo1", 90);
        game.getDiscardActionCards().put("blitz", 91);
        game.getActionCards().clear();

        game.drawActionCard(USER_ID);

        assertThat(player.getActionCards()).containsOnlyKeys("blitz");
        assertThat(game.getDiscardActionCards()).isEmpty();
    }

    @Test
    void removingTakesEveryPrintingFromPileAndDiscardButLeavesHands() {
        game.getActionCards().remove("sabo1");
        player.setActionCard("sabo1");
        game.getActionCards().remove("sabo2");
        game.getDiscardActionCards().put("sabo2", 7);

        DeckRecipeService.removeActionCard(game, "sabo1");

        assertThat(game.getActionCards()).noneMatch(id -> id.startsWith("sabo"));
        assertThat(game.getDiscardActionCards()).doesNotContainKey("sabo2");
        assertThat(player.getActionCards()).containsKey("sabo1");
        assertThat(game.getDeckRecipe(Constants.AC_DECK).getRemoveCards())
                .containsExactlyInAnyOrder("sabo1", "sabo2", "sabo3", "sabo4");
    }

    @Test
    void copiesAddExtraIdsAndClearingRestoresTheBaseDeck() {
        DeckRecipeService.setActionCardCopies(game, "assassin", 3);

        assertThat(game.getActionCards()).contains("assassinextra1", "assassinextra2");
        assertThat(game.getActionCardFullDeckSize()).isEqualTo(TE_SIZE + 2);

        DeckRecipeService.clearActionCardRecipe(game);
        assertThat(game.getDeckRecipe(Constants.AC_DECK)).isNull();
        assertThat(game.getActionCards()).doesNotContain("assassinextra1").hasSize(TE_SIZE);
    }

    @Test
    void automaticDeckSwitchKeepsTheChangesOnTheNewBase() {
        DeckRecipeService.removeActionCard(game, "sabo1");

        game.validateAndSetActionCardDeck(null, Mapper.getDeck("action_cards_pok"));

        assertThat(game.getAcDeckID()).isEqualTo("action_cards_pok");
        assertThat(game.getActionCards()).noneMatch(id -> id.startsWith("sabo"));
    }

    @Test
    void recipesAreUnofficialByDefaultAndAdditionsAreTracked() {
        DeckRecipeService.removeActionCard(game, "sabo1");
        assertThat(game.deckRecipesCountAsOfficial()).isFalse();
        assertThat(game.hasDeckRecipeAdditionsOrCopies()).isFalse();

        DeckRecipeService.addActionCard(game, firstDsCardNotInTe());
        assertThat(game.hasDeckRecipeAdditionsOrCopies()).isTrue();
    }

    // DS contains all of PoK: removing an added deck undoes the addition and keeps the base deck's cards.
    // Removing a deck that was never added still takes every one of its cards out.
    @Test
    void removingAnAddedDeckUndoesItButRemovingAnotherDeckStripsItsCards() {
        game.resetActionCardDeck(Mapper.getDeck("action_cards_pok"));
        int pokSize = game.getActionCardFullDeckSize();
        DeckRecipeService.addActionCardDeck(game, "action_cards_ds");
        assertThat(game.getActionCardFullDeckSize()).isGreaterThan(pokSize);

        DeckRecipeService.removeActionCardDeck(game, "action_cards_ds");
        assertThat(game.getDeckRecipe(Constants.AC_DECK)).isNull();
        assertThat(game.getActionCards()).hasSize(pokSize).contains("sabo1");

        DeckRecipeService.removeActionCardDeck(game, "action_cards_basegame");
        assertThat(game.getActionCards()).doesNotContain("sabo1");
    }

    @Test
    void acd2BasePlusOtherCardsIsNoLongerAcd2() {
        game.resetActionCardDeck(Mapper.getDeck("action_deck_2_pok_te"));
        assertThat(game.isAcd2()).isTrue();

        DeckRecipeService.addActionCardDeck(game, "action_cards_pok");

        assertThat(game.isAcd2()).isFalse();
    }

    @Test
    void importedV1ExclusionsBecomeAStoredRecipeAndExportRoundTrips() {
        importInto(
                game, "{\"slots\":{\"ac_deck\":\"action_cards_te\"},\"exclusions\":{\"action_cards_te\":[\"abs\"]}}");
        assertThat(game.getDeckRecipe(Constants.AC_DECK).getRemoveCards()).containsExactly("abs");

        Game copy = new Game();
        copy.setName("deck-recipe-copy");
        copy.addPlayer(USER_ID, "winnu");
        importInto(copy, DeckConfigImportService.exportDeckConfig(game));

        assertThat(copy.getDeckRecipe(Constants.AC_DECK)).isEqualTo(game.getDeckRecipe(Constants.AC_DECK));
        assertThat(copy.getActionCards()).doesNotContain("abs").hasSize(TE_SIZE - 1);
    }

    @Test
    void loadingAnOldConfigWarnsAboutChangedCardsButStillImports() {
        DeckRecipeService.removeActionCard(game, "sabo1");
        DeckConfigImportService.DeckConfigIO saved = JsonMapperManager.basic()
                .readValue(
                        DeckConfigImportService.exportDeckConfig(game, Set.of(Constants.AC_DECK)),
                        DeckConfigImportService.DeckConfigIO.class);
        assertThat(saved.getSlots()).containsOnlyKeys(Constants.AC_DECK);
        // Pretend the deck data changed after saving: one card was dropped, one card no longer exists.
        List<String> oldSnapshot = new ArrayList<>(saved.getSnapshot().get(Constants.AC_DECK));
        oldSnapshot.remove("assassin");
        oldSnapshot.add("retired_card");
        saved.getSnapshot().put(Constants.AC_DECK, oldSnapshot);

        String summary = importInto(game, JsonMapperManager.basic().writeValueAsString(saved));

        assertThat(summary)
                .contains("ac_deck: the deck changed since this config was saved")
                .contains("1 card(s) now included that were not: assassin")
                .contains("1 saved card(s) no longer included: retired_card");
        assertThat(game.getActionCards()).contains("assassin").noneMatch(id -> id.startsWith("sabo"));
    }

    private static String importInto(Game target, String json) {
        // The event is only used for messages and SetDeckService's optional reset_deck lookup.
        SlashCommandInteractionEvent event = mock(SlashCommandInteractionEvent.class);
        when(event.getOption(eq("reset_deck"), eq(Boolean.FALSE), any())).thenReturn(false);
        return DeckConfigImportService.applyConfig(
                event, target, JsonMapperManager.basic().readValue(json, DeckConfigImportService.DeckConfigIO.class));
    }

    private static String firstDsCardNotInTe() {
        Set<String> te = Set.copyOf(Mapper.getDeck("action_cards_te").getCardIDs());
        DeckModel ds = Mapper.getDeck("action_cards_ds");
        return ds.getCardIDs().stream()
                .filter(id -> !te.contains(id))
                .filter(id -> Mapper.getActionCard(id).getSource() == ComponentSource.ds)
                .findFirst()
                .orElseThrow();
    }
}
