package ti4.service.game;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import ti4.model.DeckModel;
import ti4.model.DeckRecipe;
import ti4.model.Mapper;
import ti4.model.Source.ComponentSource;
import ti4.testUtils.BaseTi4Test;

class DeckRecipeResolverTest extends BaseTi4Test {

    private static final DeckModel POK = Mapper.getDeck("action_cards_pok");
    private static final DeckModel TE = Mapper.getDeck("action_cards_te");

    @Test
    void emptyRecipeLeavesTheBaseDeckAlone() {
        assertThat(DeckRecipeResolver.resolve(TE, new DeckRecipe())).isSameAs(TE);
        assertThat(DeckRecipeResolver.resolve(TE, null)).isSameAs(TE);
    }

    @Test
    void overlappingAddedDeckDoesNotDuplicateIds() {
        // Every PoK card is also in the TE deck, so adding TE to PoK must equal TE, not PoK twice.
        DeckRecipe recipe = new DeckRecipe();
        recipe.getAddDecks().add("action_cards_te");

        DeckModel resolved = DeckRecipeResolver.resolve(POK, recipe);

        assertThat(resolved.getAlias()).isEqualTo("action_cards_pok");
        assertThat(resolved.getCardIDs()).doesNotHaveDuplicates().hasSize(TE.getCardCount());
    }

    @Test
    void copiesExpandToExtraIdsAndRemovalTakesEveryCopy() {
        DeckRecipe recipe = new DeckRecipe();
        recipe.getCopies().put("sabo1", 3);
        recipe.setAllCopies(2);

        List<String> cards = DeckRecipeResolver.resolve(TE, recipe).getCardIDs();
        assertThat(cards).contains("sabo1", "sabo1extra1", "sabo1extra2", "sabo2extra1");
        assertThat(cards).doesNotContain("sabo2extra2").hasSize(TE.getCardCount() * 2 + 1);

        recipe.getRemoveCards().add("sabo1");
        assertThat(DeckRecipeResolver.resolve(TE, recipe).getCardIDs()).noneMatch(id -> id.startsWith("sabo1"));
    }

    @Test
    void copyCountBelowPrintedExtrasTrimsThem() {
        DeckModel thirtyK = Mapper.getDeck("action_cards_pok_te_30k_jmsc");
        String printedExtra = thirtyK.getCardIDs().stream()
                .filter(id -> id.endsWith("extra2"))
                .findFirst()
                .orElseThrow();
        String baseId = DeckRecipeResolver.baseId(printedExtra);
        DeckRecipe recipe = new DeckRecipe();
        recipe.getCopies().put(baseId, 1);

        assertThat(DeckRecipeResolver.resolve(thirtyK, recipe).getCardIDs())
                .contains(baseId)
                .doesNotContain(baseId + "extra1", baseId + "extra2");
    }

    @Test
    void acd2DetectionNeedsEveryAddedCardToBeAcd2() {
        DeckRecipe acd2Only = new DeckRecipe();
        acd2Only.getAddDecks().add("action_deck_2");
        DeckRecipe mixed = DeckRecipe.copyOf(acd2Only);
        mixed.getAddCards().add("sabo1");

        assertThat(DeckRecipeResolver.addsOnlyActionCardsFrom(acd2Only, ComponentSource.action_deck_2))
                .isTrue();
        assertThat(DeckRecipeResolver.addsOnlyActionCardsFrom(mixed, ComponentSource.action_deck_2))
                .isFalse();
    }

    // Switching TE to PoK: removing or copying a TE-only card (Strategize) no longer applies, Sabotage still does.
    @Test
    void changesTheNewBaseLacksAreReportedAsUnused() {
        DeckRecipe recipe = new DeckRecipe();
        recipe.getRemoveCards().addAll(List.of("strategize1", "sabo1"));
        recipe.getCopies().put("strategize2", 2);

        assertThat(DeckRecipeResolver.unusedChanges(TE, recipe)).isEmpty();
        assertThat(DeckRecipeResolver.unusedChanges(POK, recipe)).containsExactly("strategize1", "strategize2");
    }
}
