package ti4.service.game;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ti4.game.Game;
import ti4.game.Player;
import ti4.helpers.Constants;
import ti4.message.componentsV2.ComponentPanel;
import ti4.model.Mapper;
import ti4.model.Source.ComponentSource;
import ti4.testUtils.BaseTi4Test;

class DeckEditorPanelTest extends BaseTi4Test {

    private Game game;
    private Player player;

    @BeforeEach
    void setUp() {
        game = new Game();
        game.setName("deck-editor-test");
        player = game.addPlayer("test-user-id", "winnu");
        game.resetActionCardDeck(Mapper.getDeck("action_cards_te"));
    }

    // Every card set must render within Discord's limits: 25 options per menu, 40 components, 4000 characters.
    @Test
    void everyCardSetRendersWithinDiscordLimits() {
        Set<ComponentSource> sources = Mapper.getActionCards().values().stream()
                .map(card -> card.getSource())
                .filter(source -> source != null)
                .collect(Collectors.toSet());
        for (ComponentSource source : sources) {
            for (int page = 0; page < 3; page++) {
                var components = DeckEditorPanel.build(game, source, page, "notice", page == 1);
                assertThat(ComponentPanel.fits(components))
                        .as(source + " page " + page)
                        .isTrue();
            }
        }
    }

    // Unticking a card takes every printing of it out of the pile; a held one stays in the hand.
    // Ticking it again puts the others back.
    @Test
    void bulkRemoveAndAddWorkOnWholeGroups() {
        game.getActionCards().remove("sabo1");
        player.setActionCard("sabo1");
        List<String> sabotage = List.of("sabo1", "sabo2", "sabo3", "sabo4");

        DeckRecipeService.changeActionCards(game, List.of(), sabotage);
        assertThat(game.getActionCards()).noneMatch(id -> id.startsWith("sabo"));
        assertThat(player.getActionCards()).containsKey("sabo1");

        DeckRecipeService.changeActionCards(game, sabotage, List.of());
        assertThat(game.getActionCards()).contains("sabo2", "sabo3", "sabo4").doesNotContain("sabo1");
        assertThat(game.getDeckRecipe(Constants.AC_DECK)).isNull();
    }

    // A menu only applies what the player changed in it, compared with the ticks it showed, so an old
    // panel can't undo a change made elsewhere to a card the player didn't touch.
    @Test
    void menuAppliesOnlyTheTicksThePlayerChanged() {
        var assassin = new DeckEditorPanel.CardGroup("Assassin", List.of("assassin"));
        var blitz = new DeckEditorPanel.CardGroup("Blitz", List.of("blitz"));
        var sabotage = new DeckEditorPanel.CardGroup("Sabotage", List.of("sabo1", "sabo2"));
        List<String> add = new ArrayList<>();
        List<String> remove = new ArrayList<>();

        DeckEditorPanel.changedGroups(
                List.of(assassin, blitz, sabotage), Set.of("assassin", "sabo1"), Set.of("assassin", "blitz"), add, remove);

        assertThat(add).containsExactly("blitz");
        assertThat(remove).containsExactly("sabo1", "sabo2");
    }

    @Test
    void copiesTextAcceptsNamesAndIdsAndReportsTheRest() {
        List<String> problems = new ArrayList<>();
        Map<String, Integer> copies = DeckEditorPanel.parseCopies(
                game, "Assassin x3\nsabo1 x2\n\nSabotage x2\nNot A Card x2\nBribery", problems);

        assertThat(copies).containsExactly(Map.entry("assassin", 3), Map.entry("sabo1", 2));
        assertThat(problems).hasSize(3);

        DeckRecipeService.setAllActionCardCopies(game, copies);
        assertThat(game.getActionCards()).contains("assassinextra2", "sabo1extra1");
        DeckRecipeService.setAllActionCardCopies(game, Map.of("assassin", 2));
        assertThat(game.getActionCards()).contains("assassinextra1").doesNotContain("assassinextra2", "sabo1extra1");
    }
}
