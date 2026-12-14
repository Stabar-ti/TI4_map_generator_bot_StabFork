package ti4.game.persistence.migration;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import lombok.experimental.UtilityClass;
import ti4.draft.DraftBag;
import ti4.draft.DraftItem;
import ti4.game.Game;
import ti4.game.Player;
import ti4.game.Tile;
import ti4.game.UnitHolder;
import ti4.helpers.Constants;
import ti4.logging.BotLogger;
import ti4.model.DeckRecipe;
import ti4.model.Mapper;

@UtilityClass
class MigrationHelper {

    static boolean replaceTokens(Game game, Map<String, String> replacements) {
        boolean found = false;
        for (Tile t : game.getTileMap().values()) {
            for (UnitHolder uh : t.getUnitHolders().values()) {
                Set<String> oldList = new HashSet<>(uh.getTokenList());
                for (Map.Entry<String, String> entry : replacements.entrySet()) {
                    if (oldList.contains(entry.getKey())) {
                        uh.removeToken(entry.getKey());
                        uh.addToken(entry.getValue());
                        found = true;
                    }
                }
            }
        }
        return found;
    }

    static boolean replaceStage1s(Game game, List<String> decksToCheck, Map<String, String> replacements) {
        if (!decksToCheck.contains(game.getStage1PublicDeckID())) {
            return false;
        }

        boolean mapNeededMigrating = false;
        for (Map.Entry<String, String> entry : replacements.entrySet()) {
            String toReplace = entry.getKey();
            String replacement = entry.getValue();

            mapNeededMigrating |= replace(game.getPublicObjectives1(), toReplace, replacement);
            mapNeededMigrating |= replaceKey(game.getRevealedPublicObjectives(), toReplace, replacement);
            mapNeededMigrating |= replaceKey(game.getScoredPublicObjectives(), toReplace, replacement);
        }
        return mapNeededMigrating;
    }

    static boolean replaceActionCards(Game game, List<String> decksToCheck, Map<String, String> replacements) {
        DeckRecipe recipe = game.getDeckRecipe(Constants.AC_DECK);
        boolean recipeUsesDeck = recipe != null
                && (recipe.getAddDecks().stream().anyMatch(decksToCheck::contains)
                        || mentionsAny(recipe, replacements.keySet()));
        if (!decksToCheck.contains(game.getAcDeckID()) && !recipeUsesDeck) {
            return false;
        }

        boolean mapNeededMigrating = false;
        for (Map.Entry<String, String> entry : replacements.entrySet()) {
            String toReplace = entry.getKey();
            String replacement = entry.getValue();

            mapNeededMigrating |= replace(game.getActionCards(), toReplace, replacement);
            mapNeededMigrating |= replaceKey(game.getDiscardActionCards(), toReplace, replacement);
            mapNeededMigrating |= replaceKey(game.getDiscardACStatus(), toReplace, replacement);
            mapNeededMigrating |= replace(game.getPlayedActionCards(), toReplace, replacement);

            for (Player player : game.getRealPlayers()) {
                mapNeededMigrating |= replaceKey(player.getActionCards(), toReplace, replacement);
            }
            if (recipe != null) {
                mapNeededMigrating |= replace(recipe.getAddCards(), toReplace, replacement);
                mapNeededMigrating |= replace(recipe.getRemoveCards(), toReplace, replacement);
                mapNeededMigrating |= replaceKey(recipe.getCopies(), toReplace, replacement);
            }
        }
        return mapNeededMigrating;
    }

    private static boolean mentionsAny(DeckRecipe recipe, Set<String> cardIds) {
        return cardIds.stream()
                .anyMatch(id -> recipe.getAddCards().contains(id)
                        || recipe.getRemoveCards().contains(id)
                        || recipe.getCopies().containsKey(id));
    }

    static boolean keepOldActionCardDeckVersion(
            Game game, String deckAlias, List<String> cardsAddedToDeck, List<String> cardsDroppedFromDeck) {
        DeckRecipe current = game.getDeckRecipe(Constants.AC_DECK);
        boolean gameUsesDeck = deckAlias.equals(game.getAcDeckID())
                || (current != null && current.getAddDecks().contains(deckAlias));
        if (!gameUsesDeck) return false;

        DeckRecipe recipe = DeckRecipe.copyOf(current);
        boolean changed = false;
        for (String cardId : cardsAddedToDeck) {
            if (recipe.getAddCards().contains(cardId) || recipe.getRemoveCards().contains(cardId)) continue;
            if (anotherDeckHolds(game, recipe, deckAlias, cardId)) continue;
            recipe.getRemoveCards().add(cardId);
            changed = true;
        }
        for (String cardId : cardsDroppedFromDeck) {
            if (!Mapper.isValidActionCard(cardId)) continue;
            if (recipe.getAddCards().contains(cardId) || recipe.getRemoveCards().contains(cardId)) continue;
            if (anotherDeckHolds(game, recipe, deckAlias, cardId)) continue;
            recipe.getAddCards().add(cardId);
            changed = true;
        }
        if (changed) game.setDeckRecipe(Constants.AC_DECK, recipe);
        return changed;
    }

    private static boolean anotherDeckHolds(Game game, DeckRecipe recipe, String changedDeck, String cardId) {
        return Stream.concat(Stream.of(game.getAcDeckID()), recipe.getAddDecks().stream())
                .filter(alias -> !alias.equals(changedDeck))
                .map(Mapper::getDeck)
                .anyMatch(deck -> deck != null && deck.getCardIDs().contains(cardId));
    }

    static boolean replaceAgendaCards(Game game, List<String> decksToCheck, Map<String, String> replacements) {
        if (!decksToCheck.contains(game.getAgendaDeckID())) {
            return false;
        }

        boolean mapNeededMigrating = false;
        for (Map.Entry<String, String> entry : replacements.entrySet()) {
            String toReplace = entry.getKey();
            String replacement = entry.getValue();

            mapNeededMigrating |= replace(game.getAgendas(), toReplace, replacement);
            mapNeededMigrating |= replaceKey(game.getDiscardAgendas(), toReplace, replacement);
            mapNeededMigrating |= replaceKey(game.getSentAgendas(), toReplace, replacement);
            mapNeededMigrating |= replaceKey(game.getLaws(), toReplace, replacement);
            mapNeededMigrating |= replaceKey(game.getLawsInfo(), toReplace, replacement);
        }
        return mapNeededMigrating;
    }

    private static <K, V> boolean replaceKey(Map<K, V> map, K toReplace, K replacement) {
        if (map.containsKey(toReplace)) {
            V value = map.get(toReplace);
            map.put(replacement, value);
            map.remove(toReplace);
            return true;
        }
        return false;
    }

    private static <K> boolean replace(Set<K> set, K toReplace, K replacement) {
        if (set.remove(toReplace)) {
            set.add(replacement);
            return true;
        }
        return false;
    }

    private static <K> boolean replace(List<K> list, K toReplace, K replacement) {
        boolean replaced = false;
        int index = list.indexOf(toReplace);
        while (index > -1) {
            list.set(index, replacement);
            replaced = true;
            index = list.indexOf(toReplace);
        }
        return replaced;
    }

    public static void swapBagItem(DraftBag bag, int index, DraftItem newItem) {
        BotLogger.info(String.format(
                "Draft Bag replacing %s with %s", bag.Contents.get(index).getAlias(), newItem.getAlias()));
        bag.Contents.remove(index);
        bag.Contents.add(index, newItem);
    }
}
