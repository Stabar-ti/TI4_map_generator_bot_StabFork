package ti4.service.game;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.experimental.UtilityClass;
import ti4.game.Game;
import ti4.game.Player;
import ti4.helpers.Constants;
import ti4.helpers.RandomHelper;
import ti4.model.ActionCardModel;
import ti4.model.DeckModel;
import ti4.model.DeckRecipe;
import ti4.model.Mapper;
import ti4.service.tigl.TiglSetupService;

@UtilityClass
public class DeckRecipeService {

    private static final int MAX_LISTED_CARDS = 40;

    public static String addActionCard(Game game, String cardId) {
        ActionCardModel card = actionCard(cardId);
        if (card == null) return "Unknown action card `" + cardId + "`.";
        if (effectiveCards(game).contains(cardId))
            return card.getName() + " (`" + cardId + "`) is already in the deck.";

        DeckRecipe recipe = currentRecipe(game);
        recipe.getRemoveCards().remove(cardId);
        recipe.getRemoveCards().remove(DeckRecipeResolver.baseId(cardId));
        if (!resolve(game, recipe).contains(cardId)) recipe.getAddCards().add(cardId);
        return apply(game, recipe, "Added " + card.getName() + " (`" + cardId + "`).");
    }

    public static String removeActionCard(Game game, String cardId) {
        ActionCardModel card = actionCard(cardId);
        if (card == null) return "Unknown action card `" + cardId + "`.";
        List<String> printings = effectiveCards(game).stream()
                .filter(id -> sameCardName(id, card.getName()))
                .toList();
        if (printings.isEmpty()) return card.getName() + " is not in the deck.";

        DeckRecipe recipe = currentRecipe(game);
        for (String id : printings) {
            recipe.getAddCards().remove(id);
            recipe.getCopies().remove(DeckRecipeResolver.baseId(id));
        }
        Set<String> stillIn = new HashSet<>(resolve(game, recipe));
        for (String id : printings) {
            String baseId = DeckRecipeResolver.baseId(id);
            if (stillIn.contains(id) && !recipe.getRemoveCards().contains(baseId)) {
                recipe.getRemoveCards().add(baseId);
            }
        }
        return apply(game, recipe, "Removed every " + card.getName() + " (" + printings.size() + " cards).");
    }

    public static String setActionCardCopies(Game game, String cardId, int copies) {
        ActionCardModel card = actionCard(cardId);
        if (card == null) return "Unknown action card `" + cardId + "`.";
        String baseId = DeckRecipeResolver.baseId(cardId);
        if (!effectiveCards(game).contains(baseId)) {
            return card.getName() + " (`" + baseId + "`) is not in the deck. Add it first.";
        }
        int total = Math.clamp(copies, 1, DeckRecipe.MAX_COPIES);

        DeckRecipe recipe = currentRecipe(game);
        recipe.getCopies().put(baseId, total);
        if (total == 1 && !deckWithoutCopiesHasExtras(game, recipe, baseId))
            recipe.getCopies().remove(baseId);
        return apply(game, recipe, card.getName() + " (`" + baseId + "`) now has " + total + " copies.");
    }

    public static String addActionCardDeck(Game game, String alias) {
        DeckModel deck = Mapper.getDeck(alias);
        if (deck == null || deck.getType() != DeckModel.DeckType.ACTION_CARD) {
            return "`" + alias + "` is not an action card deck.";
        }
        DeckRecipe recipe = currentRecipe(game);
        if (alias.equals(game.getAcDeckID()) || recipe.getAddDecks().contains(alias)) {
            recipe.getRemoveCards().removeAll(deck.getCardIDs());
        } else {
            recipe.getAddDecks().add(alias);
            recipe.getRemoveCards().removeAll(deck.getCardIDs());
        }
        return apply(game, recipe, "Added every card of " + deck.getName() + ".");
    }

    public static String removeActionCardDeck(Game game, String alias) {
        DeckModel deck = Mapper.getDeck(alias);
        if (deck == null || deck.getType() != DeckModel.DeckType.ACTION_CARD) {
            return "`" + alias + "` is not an action card deck.";
        }
        DeckRecipe recipe = currentRecipe(game);
        if (recipe.getAddDecks().remove(alias)) {
            return apply(game, recipe, "Took back the cards " + deck.getName() + " added.");
        }
        recipe.getAddCards().removeAll(deck.getCardIDs());
        Set<String> stillIn = new HashSet<>(resolve(game, recipe));
        for (String id : deck.getCardIDs()) {
            String baseId = DeckRecipeResolver.baseId(id);
            if (stillIn.contains(id) && !recipe.getRemoveCards().contains(baseId)) {
                recipe.getRemoveCards().add(baseId);
            }
        }
        return apply(game, recipe, "Removed every card of " + deck.getName() + ".");
    }

    public static String changeActionCards(Game game, Collection<String> addIds, Collection<String> removeIds) {
        if (addIds.isEmpty() && removeIds.isEmpty()) return "Nothing changed.";
        DeckRecipe recipe = currentRecipe(game);
        Set<String> removeBaseIds = new LinkedHashSet<>();
        removeIds.forEach(id -> removeBaseIds.add(DeckRecipeResolver.baseId(id)));
        recipe.getAddCards().removeIf(id -> removeBaseIds.contains(DeckRecipeResolver.baseId(id)));
        removeBaseIds.forEach(recipe.getCopies()::remove);
        Set<String> stillIn = baseIds(resolve(game, recipe));
        for (String baseId : removeBaseIds) {
            if (stillIn.contains(baseId) && !recipe.getRemoveCards().contains(baseId)) {
                recipe.getRemoveCards().add(baseId);
            }
        }

        List<String> toAdd = addIds.stream()
                .filter(id -> !removeBaseIds.contains(DeckRecipeResolver.baseId(id)))
                .toList();
        recipe.getRemoveCards().removeAll(toAdd);
        Set<String> nowIn = new HashSet<>(resolve(game, recipe));
        for (String id : toAdd) {
            if (!nowIn.contains(id) && !recipe.getAddCards().contains(id))
                recipe.getAddCards().add(id);
        }
        return apply(game, recipe, "Updated the action card deck.");
    }

    public static String setAllActionCardCopies(Game game, Map<String, Integer> copiesByBaseId) {
        DeckRecipe recipe = currentRecipe(game);
        Set<String> touched = new LinkedHashSet<>(recipe.getCopies().keySet());
        touched.addAll(copiesByBaseId.keySet());
        for (String baseId : touched) {
            int total = Math.clamp(copiesByBaseId.getOrDefault(baseId, 1), 1, DeckRecipe.MAX_COPIES);
            recipe.getCopies().put(baseId, total);
            if (total == 1 && !deckWithoutCopiesHasExtras(game, recipe, baseId))
                recipe.getCopies().remove(baseId);
        }
        return apply(game, recipe, "Updated the extra copies.");
    }

    public static String baseActionCardDeckName(Game game) {
        DeckModel base = Mapper.getDeck(game.getAcDeckID());
        return base == null ? game.getAcDeckID() : base.getName();
    }

    public static Map<String, Integer> actionCardCopies(Game game) {
        DeckRecipe recipe = game.getDeckRecipe(Constants.AC_DECK);
        return recipe == null ? Map.of() : recipe.getCopies();
    }

    public static Set<String> actionCardBaseIdsInDeck(Game game) {
        return baseIds(effectiveCards(game));
    }

    private static Set<String> baseIds(List<String> cardIds) {
        Set<String> baseIds = new HashSet<>();
        cardIds.forEach(id -> baseIds.add(DeckRecipeResolver.baseId(id)));
        return baseIds;
    }

    public static String clearActionCardRecipe(Game game) {
        if (game.getDeckRecipe(Constants.AC_DECK) == null) return "The action card deck has no changes to clear.";
        return apply(game, null, "Cleared every change to the action card deck.");
    }

    public static String describeActionCardDeck(Game game) {
        DeckRecipe recipe = game.getDeckRecipe(Constants.AC_DECK);
        DeckModel base = Mapper.getDeck(game.getAcDeckID());
        String baseName = base == null ? game.getAcDeckID() : base.getName() + " (`" + base.getAlias() + "`)";
        StringBuilder sb = new StringBuilder("**Action card deck:** ").append(baseName);
        if (recipe == null) {
            return sb.append(" — unchanged, ")
                    .append(game.getActionCardFullDeckSize())
                    .append(" cards.")
                    .toString();
        }
        sb.append(" — customised, ").append(game.getActionCardFullDeckSize()).append(" cards.");
        for (String alias : recipe.getAddDecks()) {
            DeckModel added = Mapper.getDeck(alias);
            sb.append("\n- Added deck: ").append(added == null ? alias : added.getName() + " (`" + alias + "`)");
        }
        appendCardList(sb, "Added cards", recipe.getAddCards());
        appendCardList(sb, "Removed cards", recipe.getRemoveCards());
        for (Map.Entry<String, Integer> copies : recipe.getCopies().entrySet()) {
            sb.append("\n- ").append(cardName(copies.getKey())).append(" ×").append(copies.getValue());
        }
        if (recipe.getAllCopiesOrOne() > 1) {
            sb.append("\n- Every card ×").append(recipe.getAllCopiesOrOne());
        }
        return sb.toString();
    }

    static String apply(Game game, DeckRecipe recipe, String headline) {
        Set<String> before = new LinkedHashSet<>(effectiveCards(game));
        game.setDeckRecipe(Constants.AC_DECK, recipe);
        Set<String> after = new LinkedHashSet<>(effectiveCards(game));

        Set<String> outsidePile = new HashSet<>(DeckConfigSlot.ACTION_CARDS.cardsOutsideDrawPile(game));
        List<String> pile = game.getActionCards();
        int shuffledIn = 0;
        for (String id : after) {
            if (before.contains(id) || pile.contains(id) || outsidePile.contains(id)) continue;
            pile.add(RandomHelper.current().nextInt(pile.size() + 1), id);
            shuffledIn++;
        }
        int takenOut = 0;
        int held = 0;
        for (String id : before) {
            if (after.contains(id)) continue;
            if (pile.remove(id) || game.getDiscardActionCards().remove(id) != null) {
                game.getDiscardACStatus().remove(id);
                takenOut++;
            } else if (isInAHand(game, id)) {
                held++;
            }
        }
        game.removeOverruleIfPurged();
        TiglSetupService.recheckLadder(game);

        StringBuilder sb = new StringBuilder(headline);
        sb.append("\n-# ").append(shuffledIn).append(" shuffled into the draw pile, ");
        sb.append(takenOut).append(" taken out of the draw pile or discard");
        if (held > 0) sb.append(", ").append(held).append(" stay in players' hands until played");
        sb.append(". The deck now has ")
                .append(game.getActionCardFullDeckSize())
                .append(" cards.");
        return sb.toString();
    }

    private static DeckRecipe currentRecipe(Game game) {
        return DeckRecipe.copyOf(game.getDeckRecipe(Constants.AC_DECK));
    }

    private static List<String> effectiveCards(Game game) {
        DeckModel deck = game.getActionCardDeckModel();
        return deck == null ? List.of() : deck.getCardIDs();
    }

    private static List<String> resolve(Game game, DeckRecipe recipe) {
        DeckModel base = Mapper.getDeck(game.getAcDeckID());
        if (base == null) return List.of();
        return DeckRecipeResolver.resolve(base, recipe).getCardIDs();
    }

    private static boolean deckWithoutCopiesHasExtras(Game game, DeckRecipe recipe, String baseId) {
        DeckRecipe withoutCopies = DeckRecipe.copyOf(recipe);
        withoutCopies.getCopies().remove(baseId);
        withoutCopies.setAllCopies(null);
        return resolve(game, withoutCopies).contains(DeckRecipeResolver.copyId(baseId, 2));
    }

    private static boolean sameCardName(String cardId, String name) {
        ActionCardModel card = actionCard(cardId);
        return card != null && Objects.equals(card.getName(), name);
    }

    private static boolean isInAHand(Game game, String cardId) {
        for (Player player : game.getPlayers().values()) {
            if (player.getActionCards().containsKey(cardId)) return true;
        }
        return false;
    }

    private static void appendCardList(StringBuilder sb, String label, List<String> cardIds) {
        if (cardIds.isEmpty()) return;
        List<String> names = new ArrayList<>();
        for (String id : cardIds.subList(0, Math.min(cardIds.size(), MAX_LISTED_CARDS))) {
            names.add(cardName(id));
        }
        sb.append("\n- ").append(label).append(" (").append(cardIds.size()).append("): ");
        sb.append(String.join(", ", names));
        if (cardIds.size() > MAX_LISTED_CARDS) {
            sb.append(" …and ").append(cardIds.size() - MAX_LISTED_CARDS).append(" more (see the export)");
        }
    }

    private static String cardName(String cardId) {
        ActionCardModel card = actionCard(cardId);
        return card == null ? cardId : card.getName();
    }

    private static ActionCardModel actionCard(String cardId) {
        return Mapper.isValidActionCard(cardId) ? Mapper.getActionCard(cardId) : null;
    }
}
