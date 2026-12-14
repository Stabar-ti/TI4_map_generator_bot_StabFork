package ti4.service.game;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import ti4.model.ActionCardModel;
import ti4.model.DeckModel;
import ti4.model.DeckRecipe;
import ti4.model.Mapper;
import ti4.model.Source.ComponentSource;

@UtilityClass
public class DeckRecipeResolver {

    private static final Pattern COPY_SUFFIX = Pattern.compile("extra\\d+$");
    private static final int LIST_CAP = 20;

    public static DeckModel resolve(DeckModel base, DeckRecipe recipe) {
        if (base == null || recipe == null || recipe.isEmpty()) return base;
        DeckModel resolved = new DeckModel();
        resolved.setAlias(base.getAlias());
        resolved.setName(base.getName());
        resolved.setType(base.getType());
        resolved.setDescription(base.getDescription());
        resolved.setSource(base.getSource());
        resolved.setCardIDs(resolveCardIds(base, recipe));
        return resolved;
    }

    public static String baseId(String cardId) {
        return COPY_SUFFIX.matcher(cardId).replaceFirst("");
    }

    public static String copyId(String baseId, int copyNumber) {
        return copyNumber <= 1 ? baseId : baseId + "extra" + (copyNumber - 1);
    }

    public static boolean addsOnlyActionCardsFrom(DeckRecipe recipe, ComponentSource source) {
        boolean decksMatch = recipe.getAddDecks().stream()
                .map(Mapper::getDeck)
                .allMatch(deck ->
                        deck != null && deck.getCardIDs().stream().allMatch(id -> isActionCardFrom(id, source)));
        return decksMatch && recipe.getAddCards().stream().allMatch(id -> isActionCardFrom(id, source));
    }

    public static boolean isActionCardFrom(String cardId, ComponentSource source) {
        if (!Mapper.isValidActionCard(cardId)) return false;
        ActionCardModel card = Mapper.getActionCard(cardId);
        return card != null && card.getSource() == source;
    }

    public static List<String> unusedChanges(DeckModel base, DeckRecipe recipe) {
        Set<String> available = new HashSet<>();
        if (base != null) base.getCardIDs().forEach(id -> available.add(baseId(id)));
        for (String alias : recipe.getAddDecks()) {
            DeckModel added = Mapper.getDeck(alias);
            if (added != null) added.getCardIDs().forEach(id -> available.add(baseId(id)));
        }
        recipe.getAddCards().forEach(id -> available.add(baseId(id)));
        List<String> unused = new ArrayList<>();
        recipe.getRemoveCards().stream()
                .filter(id -> !available.contains(baseId(id)))
                .forEach(unused::add);
        recipe.getCopies().keySet().stream()
                .filter(id -> !available.contains(id) && !unused.contains(id))
                .forEach(unused::add);
        return unused;
    }

    public static String listCapped(List<String> ids) {
        int shown = Math.min(ids.size(), LIST_CAP);
        String list = String.join(", ", ids.subList(0, shown));
        return ids.size() > shown ? list + " and " + (ids.size() - shown) + " more" : list;
    }

    public static boolean takesOut(DeckRecipe recipe, Set<String> effectiveDeckIds, String cardId) {
        if (effectiveDeckIds.contains(cardId)) return false;
        String baseId = baseId(cardId);
        return !baseId.equals(cardId)
                || recipe.getRemoveCards().contains(cardId)
                || recipe.getRemoveCards().contains(baseId);
    }

    static List<String> resolveCardIds(DeckModel base, DeckRecipe recipe) {
        Set<String> cards = new LinkedHashSet<>(base.getCardIDs());
        for (String alias : recipe.getAddDecks()) {
            DeckModel added = Mapper.getDeck(alias);
            if (added != null && added.getType() == base.getType()) cards.addAll(added.getCardIDs());
        }
        cards.addAll(recipe.getAddCards());
        Set<String> removed = new HashSet<>(recipe.getRemoveCards());
        cards.removeIf(id -> removed.contains(id) || removed.contains(baseId(id)));
        applyCopies(cards, recipe);
        return new ArrayList<>(cards);
    }

    private static void applyCopies(Set<String> cards, DeckRecipe recipe) {
        int allCopies = recipe.getAllCopiesOrOne();
        Map<String, Integer> copies = recipe.getCopies();
        Set<String> baseIds = new LinkedHashSet<>();
        for (String id : cards) baseIds.add(baseId(id));

        for (String baseId : baseIds) {
            Integer explicit = copies.get(baseId);
            if (explicit != null) {
                setCopyCount(cards, baseId, Math.clamp(explicit, 1, DeckRecipe.MAX_COPIES));
            } else if (allCopies > 1) {
                raiseCopyCount(cards, baseId, allCopies);
            }
        }
    }

    private static void setCopyCount(Set<String> cards, String baseId, int total) {
        raiseCopyCount(cards, baseId, total);
        for (int copy = total + 1; copy <= DeckRecipe.MAX_COPIES; copy++) {
            cards.remove(copyId(baseId, copy));
        }
    }

    private static void raiseCopyCount(Set<String> cards, String baseId, int total) {
        for (int copy = 2; copy <= total; copy++) {
            cards.add(copyId(baseId, copy));
        }
    }
}
