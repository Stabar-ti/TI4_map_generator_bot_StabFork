package ti4.service.game;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.Data;
import lombok.experimental.UtilityClass;
import net.dv8tion.jda.api.events.interaction.GenericInteractionCreateEvent;
import org.apache.commons.lang3.StringUtils;
import ti4.game.Game;
import ti4.helpers.Constants;
import ti4.json.JsonMapperManager;
import ti4.logging.BotLogger;
import ti4.logging.LogOrigin;
import ti4.message.MessageHelper;
import ti4.model.DeckModel;
import ti4.model.DeckRecipe;
import ti4.model.Mapper;

@UtilityClass
public class DeckConfigImportService {

    private static final String EXPECTED_SCHEMA = "ti4-deck-editor-config";
    private static final int CURRENT_VERSION = 2;
    private static final int MAX_UNKNOWN_IDS_LISTED = 10;

    public static boolean importDeckConfig(GenericInteractionCreateEvent event, Game game, String json) {
        DeckConfigIO config;
        try {
            config = JsonMapperManager.basic().readValue(json, DeckConfigIO.class);
        } catch (Exception e) {
            MessageHelper.sendMessageToChannel(
                    event.getMessageChannel(), "Failed to parse deck config JSON: " + e.getMessage());
            return false;
        }

        String summary;
        try {
            summary = applyConfig(event, game, config);
        } catch (Exception e) {
            BotLogger.error(new LogOrigin(game), "Failed to import deck config " + Constants.solaxPing(), e);
            MessageHelper.sendMessageToChannel(
                    event.getMessageChannel(),
                    "Failed to import deck config: " + e.getMessage() + "\n-# Solax has been pinged");
            return false;
        }
        MessageHelper.sendMessageToChannel(event.getMessageChannel(), summary);
        return true;
    }

    public static String applyConfigJson(GenericInteractionCreateEvent event, Game game, String json) {
        return applyConfig(event, game, JsonMapperManager.basic().readValue(json, DeckConfigIO.class));
    }

    static String applyConfig(GenericInteractionCreateEvent event, Game game, DeckConfigIO config) {
        StringBuilder applied = new StringBuilder();
        StringBuilder problems = new StringBuilder();

        if (config.getSchema() != null && !EXPECTED_SCHEMA.equals(config.getSchema())) {
            problems.append("- Unexpected schema '")
                    .append(config.getSchema())
                    .append("' (expected '")
                    .append(EXPECTED_SCHEMA)
                    .append("') — attempting import anyway.\n");
        }

        Map<DeckConfigSlot, DeckModel> targets = resolveSlots(config, problems);
        Map<DeckConfigSlot, DeckRecipe> recipes = resolveRecipes(game, config, targets, problems);
        Map<DeckConfigSlot, List<String>> exclusions = resolveExclusions(game, config, targets, problems);
        for (Map.Entry<DeckConfigSlot, DeckModel> target : targets.entrySet()) {
            DeckConfigSlot slot = target.getKey();
            DeckModel deck = target.getValue();
            List<String> excludedIds = exclusions.getOrDefault(slot, List.of());
            int removedByRecipe = 0;
            if (slot.supportsRecipes()) {
                DeckRecipe recipe = recipeWithExclusions(recipes.get(slot), deck, excludedIds, problems);
                game.setDeckRecipe(slot.getKey(), recipe);
                deck = DeckRecipeResolver.resolve(deck, recipe);
                excludedIds = List.of();
                removedByRecipe = recipe.getRemoveCards().size();
            }
            if (slot.hasDrawPile()) {
                rebuildSlot(game, slot, deck, excludedIds, removedByRecipe, applied, problems);
            } else {
                setSlotWithoutDrawPile(event, game, slot, deck, applied, problems);
            }
            appendChangesSinceSaved(config, slot, deck, problems);
        }

        StringBuilder summary = new StringBuilder("Deck config imported.\n");
        summary.append(applied.isEmpty() ? "- No deck slots were changed.\n" : applied);
        if (!problems.isEmpty()) {
            summary.append("\nWarnings / skipped:\n").append(problems);
        }
        return summary.toString();
    }

    private static Map<DeckConfigSlot, DeckModel> resolveSlots(DeckConfigIO config, StringBuilder problems) {
        Map<DeckConfigSlot, DeckModel> targets = new LinkedHashMap<>();
        if (config.getSlots() == null) return targets;

        for (Map.Entry<String, String> entry : config.getSlots().entrySet()) {
            String slotKey = entry.getKey();
            String alias = entry.getValue();
            if (StringUtils.isBlank(alias)) continue;

            DeckConfigSlot slot = DeckConfigSlot.ofKey(slotKey);
            if (slot == null) {
                problems.append("- Slot '").append(slotKey).append("': not a settable deck slot — skipped.\n");
                continue;
            }
            DeckModel deck = Mapper.getDeck(alias);
            if (deck == null || !deck.isValid()) {
                problems.append("- Slot '")
                        .append(slotKey)
                        .append("': unknown or invalid deck '")
                        .append(alias)
                        .append("' — skipped.\n");
                continue;
            }
            if (deck.getType() != slot.getDeckType()) {
                problems.append("- Slot '")
                        .append(slotKey)
                        .append("': deck '")
                        .append(alias)
                        .append("' has the wrong type (")
                        .append(deck.getType().typeName())
                        .append(") — skipped.\n");
                continue;
            }
            targets.put(slot, deck);
        }
        return targets;
    }

    private static Map<DeckConfigSlot, DeckRecipe> resolveRecipes(
            Game game, DeckConfigIO config, Map<DeckConfigSlot, DeckModel> targets, StringBuilder problems) {
        Map<DeckConfigSlot, DeckRecipe> recipes = new LinkedHashMap<>();
        if (config.getRecipes() == null) return recipes;

        for (Map.Entry<String, DeckRecipe> entry : config.getRecipes().entrySet()) {
            DeckConfigSlot slot = DeckConfigSlot.ofKey(entry.getKey());
            if (slot == null || !slot.supportsRecipes()) {
                problems.append("- Recipe for '")
                        .append(entry.getKey())
                        .append("': card-level changes are not supported for this deck yet — skipped.\n");
                continue;
            }
            DeckModel base = targets.get(slot);
            if (base == null) base = Mapper.getDeck(slot.currentDeckId(game));
            if (base == null) {
                problems.append("- Recipe for '").append(entry.getKey()).append("': no base deck — skipped.\n");
                continue;
            }
            targets.putIfAbsent(slot, base);
            recipes.put(slot, sanitizedActionCardRecipe(entry.getValue(), problems));
        }
        return recipes;
    }

    private static DeckRecipe sanitizedActionCardRecipe(DeckRecipe recipe, StringBuilder problems) {
        DeckRecipe clean = new DeckRecipe();
        if (recipe == null) return clean;
        List<String> unknown = new ArrayList<>();
        for (String alias : recipe.getAddDecks()) {
            DeckModel deck = Mapper.getDeck(alias);
            if (deck != null && deck.getType() == DeckModel.DeckType.ACTION_CARD) {
                clean.getAddDecks().add(alias);
            } else {
                unknown.add(alias);
            }
        }
        for (String id : recipe.getAddCards()) {
            if (Mapper.isValidActionCard(id)) {
                clean.getAddCards().add(id);
            } else {
                unknown.add(id);
            }
        }
        recipe.getRemoveCards().stream().filter(StringUtils::isNotBlank).forEach(clean.getRemoveCards()::add);
        for (Map.Entry<String, Integer> copies : recipe.getCopies().entrySet()) {
            if (copies.getValue() != null && Mapper.isValidActionCard(copies.getKey())) {
                clean.getCopies().put(copies.getKey(), Math.clamp(copies.getValue(), 1, DeckRecipe.MAX_COPIES));
            } else {
                unknown.add(copies.getKey());
            }
        }
        if (recipe.getAllCopies() != null) clean.setAllCopies(recipe.getAllCopiesOrOne());
        if (!unknown.isEmpty()) {
            problems.append("- Action card recipe: ")
                    .append(unknown.size())
                    .append(" unknown deck(s) or card(s) were ignored: ")
                    .append(listCapped(unknown))
                    .append('\n');
        }
        return clean;
    }

    private static DeckRecipe recipeWithExclusions(
            DeckRecipe recipe, DeckModel base, List<String> excludedIds, StringBuilder problems) {
        DeckRecipe merged = DeckRecipe.copyOf(recipe);
        if (excludedIds.isEmpty()) return merged;
        Set<String> deckCards =
                new LinkedHashSet<>(DeckRecipeResolver.resolve(base, merged).getCardIDs());
        List<String> unknownIds = new ArrayList<>();
        for (String id : excludedIds) {
            if (!deckCards.contains(id)) {
                unknownIds.add(id);
            } else if (!merged.getRemoveCards().contains(id)) {
                merged.getRemoveCards().add(id);
            }
        }
        appendUnknownIds(problems, base, unknownIds);
        return merged;
    }

    private static void appendChangesSinceSaved(
            DeckConfigIO config, DeckConfigSlot slot, DeckModel deck, StringBuilder problems) {
        if (config.getSnapshot() == null) return;
        List<String> saved = config.getSnapshot().get(slot.getKey());
        if (saved == null) return;
        Set<String> savedCards = new LinkedHashSet<>(saved);
        Set<String> currentCards = new LinkedHashSet<>(deck.getCardIDs());
        List<String> added =
                currentCards.stream().filter(id -> !savedCards.contains(id)).toList();
        List<String> gone =
                savedCards.stream().filter(id -> !currentCards.contains(id)).toList();
        if (added.isEmpty() && gone.isEmpty()) return;

        problems.append("- ").append(slot.getKey()).append(": the deck changed since this config was saved");
        if (!added.isEmpty()) {
            problems.append(" — ")
                    .append(added.size())
                    .append(" card(s) now included that were not: ")
                    .append(listCapped(added));
        }
        if (!gone.isEmpty()) {
            problems.append(" — ")
                    .append(gone.size())
                    .append(" saved card(s) no longer included: ")
                    .append(listCapped(gone));
        }
        problems.append(". Imported anyway.\n");
    }

    public static String exportDeckConfig(Game game) {
        return exportDeckConfig(game, null);
    }

    public static Set<String> touchedSlotKeys(String json) {
        DeckConfigIO config = JsonMapperManager.basic().readValue(json, DeckConfigIO.class);
        Set<String> keys = new LinkedHashSet<>();
        if (config.getSlots() != null) keys.addAll(config.getSlots().keySet());
        if (config.getRecipes() != null) keys.addAll(config.getRecipes().keySet());
        if (config.getExclusions() != null) {
            for (String alias : config.getExclusions().keySet()) {
                DeckModel deck = Mapper.getDeck(alias);
                DeckConfigSlot slot = deck == null ? null : DeckConfigSlot.ofDeckType(deck.getType());
                if (slot != null) keys.add(slot.getKey());
            }
        }
        return keys;
    }

    public static String exportDeckConfig(Game game, Set<String> onlySlotKeys) {
        DeckConfigIO config = new DeckConfigIO();
        config.setSchema(EXPECTED_SCHEMA);
        config.setVersion(CURRENT_VERSION);
        config.setSavedAt(Instant.now().toString());
        Map<String, String> slots = new LinkedHashMap<>();
        Map<String, DeckRecipe> recipes = new LinkedHashMap<>();
        Map<String, List<String>> snapshot = new LinkedHashMap<>();
        for (DeckConfigSlot slot : DeckConfigSlot.values()) {
            String deckId = slot.currentDeckId(game);
            if (StringUtils.isBlank(deckId) || !Mapper.isValidDeck(deckId)) continue;
            if (onlySlotKeys != null && !onlySlotKeys.contains(slot.getKey())) continue;
            slots.put(slot.getKey(), deckId);
            DeckRecipe recipe = game.getDeckRecipe(slot.getKey());
            if (slot.supportsRecipes() && recipe != null) recipes.put(slot.getKey(), recipe);
            DeckModel deck = slot.supportsRecipes() ? game.getActionCardDeckModel() : Mapper.getDeck(deckId);
            snapshot.put(slot.getKey(), deck.getCardIDs());
        }
        config.setSlots(slots);
        config.setRecipes(recipes.isEmpty() ? null : recipes);
        config.setSnapshot(snapshot);
        return JsonMapperManager.basic().writerWithDefaultPrettyPrinter().writeValueAsString(config);
    }

    private static Map<DeckConfigSlot, List<String>> resolveExclusions(
            Game game, DeckConfigIO config, Map<DeckConfigSlot, DeckModel> targets, StringBuilder problems) {
        Map<DeckConfigSlot, List<String>> exclusions = new LinkedHashMap<>();
        if (config.getExclusions() == null) return exclusions;

        for (Map.Entry<String, List<String>> entry : config.getExclusions().entrySet()) {
            String alias = entry.getKey();
            List<String> cardIds = entry.getValue() == null
                    ? List.of()
                    : entry.getValue().stream().filter(StringUtils::isNotBlank).toList();
            if (cardIds.isEmpty()) continue;

            DeckModel deck = Mapper.getDeck(alias);
            DeckConfigSlot slot = deck == null ? null : DeckConfigSlot.ofDeckType(deck.getType());
            if (slot == null) {
                appendSkippedExclusions(problems, alias, cardIds, "unknown deck");
                continue;
            }
            if (!slot.hasDrawPile()) {
                appendSkippedExclusions(
                        problems, alias, cardIds, typeName(slot) + "s have no draw pile to exclude from");
                continue;
            }
            DeckModel deckAfterSlots = targets.get(slot);
            String currentAlias = deckAfterSlots != null ? deckAfterSlots.getAlias() : slot.currentDeckId(game);
            if (!alias.equals(currentAlias)) {
                appendSkippedExclusions(
                        problems,
                        alias,
                        cardIds,
                        "not the game's current " + typeName(slot) + " (current: " + currentAlias + ")");
                continue;
            }
            targets.putIfAbsent(slot, deck);
            exclusions.put(slot, cardIds);
        }
        return exclusions;
    }

    private static void rebuildSlot(
            Game game,
            DeckConfigSlot slot,
            DeckModel deck,
            List<String> excludedIds,
            int removedByRecipe,
            StringBuilder applied,
            StringBuilder problems) {
        Set<String> deckCards = new LinkedHashSet<>(deck.getNewDeck());
        Set<String> excluded = new LinkedHashSet<>();
        List<String> unknownIds = new ArrayList<>();
        for (String id : excludedIds) {
            if (deckCards.contains(id)) {
                excluded.add(id);
            } else {
                unknownIds.add(id);
            }
        }
        appendUnknownIds(problems, deck, unknownIds);

        List<String> cardsElsewhere = slot.cardsOutsideDrawPile(game);
        List<String> drawPile = deck.getNewShuffledDeck();
        drawPile.removeIf(excluded::contains);
        int removedAsElsewhere = 0;
        for (String id : cardsElsewhere) {
            if (drawPile.remove(id)) removedAsElsewhere++;
        }

        if (!slot.isEveryCardLocationTracked() && game.hasStrategyPhaseStarted()) {
            List<String> wouldReturn = untrackedMissingCards(game, slot, cardsElsewhere).stream()
                    .filter(drawPile::contains)
                    .distinct()
                    .toList();
            if (!wouldReturn.isEmpty()) {
                problems.append("- ")
                        .append(slot.getKey())
                        .append(": not rebuilt — ")
                        .append(wouldReturn.size())
                        .append(" card(s) of ")
                        .append(slot.currentDeckId(game))
                        .append(
                                " are missing without a record (purged in play, or excluded earlier) and the game has started: ")
                        .append(listCapped(wouldReturn))
                        .append(". Exclude them in the config, or use `/game set_deck` with `reset_deck`.\n");
                return;
            }
        }

        slot.install(game, deck, drawPile, excluded);
        applied.append("- ")
                .append(slot.getKey())
                .append(": rebuilt ")
                .append(deck.getAlias())
                .append(" — ")
                .append(slot.drawPile(game).size())
                .append(" in draw pile (")
                .append(excluded.size() + removedByRecipe)
                .append(" excluded, ")
                .append(removedAsElsewhere)
                .append(" in hands/discard/play)\n");
    }

    private static List<String> untrackedMissingCards(Game game, DeckConfigSlot slot, List<String> cardsElsewhere) {
        DeckModel currentDeck = Mapper.getDeck(slot.currentDeckId(game));
        if (currentDeck == null) return List.of();
        List<String> missing = currentDeck.getNewDeck();
        slot.drawPile(game).forEach(missing::remove);
        cardsElsewhere.forEach(missing::remove);
        return missing;
    }

    private static void setSlotWithoutDrawPile(
            GenericInteractionCreateEvent event,
            Game game,
            DeckConfigSlot slot,
            DeckModel deck,
            StringBuilder applied,
            StringBuilder problems) {
        if (SetDeckService.setDeck(event, game, slot.getKey(), deck, false)) {
            applied.append("- ")
                    .append(slot.getKey())
                    .append(": set to ")
                    .append(deck.getAlias())
                    .append('\n');
        } else {
            problems.append("- Slot '").append(slot.getKey()).append("': validation failed — skipped.\n");
        }
    }

    private static void appendSkippedExclusions(
            StringBuilder problems, String alias, List<String> cardIds, String reason) {
        problems.append("- Exclusions for '")
                .append(alias)
                .append("' skipped (")
                .append(cardIds.size())
                .append(" cards): ")
                .append(reason)
                .append('\n');
    }

    private static void appendUnknownIds(StringBuilder problems, DeckModel deck, List<String> unknownIds) {
        if (unknownIds.isEmpty()) return;
        problems.append("- Exclusions for '")
                .append(deck.getAlias())
                .append("': ")
                .append(unknownIds.size())
                .append(" id(s) are not in that deck and were ignored: ")
                .append(listCapped(unknownIds))
                .append('\n');
    }

    private static String listCapped(List<String> ids) {
        String listed = String.join(", ", ids.subList(0, Math.min(ids.size(), MAX_UNKNOWN_IDS_LISTED)));
        int more = ids.size() - MAX_UNKNOWN_IDS_LISTED;
        return more > 0 ? listed + " …and " + more + " more" : listed;
    }

    private static String typeName(DeckConfigSlot slot) {
        return slot.getDeckType().typeName().toLowerCase(Locale.ROOT);
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class DeckConfigIO {
        private String schema;
        private Integer version;
        private String savedAt;
        // Keyed by deck-slot name (Constants.AC_DECK, AGENDA_DECK, ...); value is a deck alias.
        private Map<String, String> slots;
        // Keyed by deck alias; value is the list of card ids to remove from that deck.
        private Map<String, List<String>> exclusions;
        private Map<String, DeckRecipe> recipes;
        private Map<String, List<String>> snapshot;
    }
}
