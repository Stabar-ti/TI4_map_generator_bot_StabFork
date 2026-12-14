package ti4.service.testbed;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import lombok.experimental.UtilityClass;
import net.dv8tion.jda.api.events.interaction.GenericInteractionCreateEvent;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import ti4.game.Game;
import ti4.helpers.Constants;
import ti4.model.DeckModel;
import ti4.model.DeckRecipe;
import ti4.model.Mapper;
import ti4.service.game.DeckConfigImportService;
import ti4.service.game.DeckEditorPanel;
import ti4.service.game.DeckRecipeService;
import ti4.spring.service.userdeckpreset.UserDeckPreset;
import ti4.spring.service.userdeckpreset.UserDeckPresetService;

@UtilityClass
class TestBedDeckRecipes {

    private static final String PRESET_NAME = "test bed";
    private static final List<String> CARD_KEYS = List.of("addCard", "removeCard");
    private static final List<String> DECK_KEYS = List.of("addDeck", "removeDeck", "switchDeck");
    private static final List<String> NO_VALUE_KEYS = List.of("clear", "reset", "reimport", "panel");
    private static final List<String> PRESET_KEYS = List.of("savePreset", "loadPreset", "deletePreset");
    static final List<String> KEYS = keys();

    private static List<String> keys() {
        List<String> keys = new ArrayList<>(CARD_KEYS);
        keys.add("copies");
        keys.addAll(DECK_KEYS);
        keys.addAll(NO_VALUE_KEYS);
        keys.addAll(PRESET_KEYS);
        return List.copyOf(keys);
    }

    @Nullable
    static String problem(String key, @Nullable String value) {
        if (!KEYS.contains(key)) return "unknown `deckRecipe` key `" + key + "`; use " + KEYS + ".";
        if (NO_VALUE_KEYS.contains(key)) return null;
        if (StringUtils.isBlank(value)) return "`deckRecipe` `" + key + "` needs a `value`.";
        if (CARD_KEYS.contains(key)) return actionCardProblem(value);
        if (DECK_KEYS.contains(key))
            return isActionCardDeck(value) ? null : "`" + value + "` is not an action card deck.";
        if (PRESET_KEYS.contains(key))
            return slotOf(value) == null ? "preset slot must be 1 to 10, not `" + value + "`." : null;
        return copiesProblem(value);
    }

    @Nullable
    private static String copiesProblem(String value) {
        String[] parts = value.split("=");
        if (parts.length != 2) return "`copies` value must be `card=count`, e.g. `assassin=3`.";
        String cardProblem = actionCardProblem(parts[0]);
        if (cardProblem != null) return cardProblem;
        int count = NumberUtils.toInt(parts[1]);
        return count < 1 || count > DeckRecipe.MAX_COPIES
                ? "`copies` count must be 1 to " + DeckRecipe.MAX_COPIES + ", not `" + parts[1] + "`."
                : null;
    }

    @Nullable
    private static String actionCardProblem(String cardId) {
        return Mapper.isValidActionCard(cardId) ? null : "unknown action card `" + cardId + "`.";
    }

    private static boolean isActionCardDeck(String alias) {
        return Mapper.isValidDeck(alias) && Mapper.getDeck(alias).getType() == DeckModel.DeckType.ACTION_CARD;
    }

    @Nullable
    private static Integer slotOf(String value) {
        int slot = NumberUtils.toInt(value);
        return UserDeckPresetService.isValidSlot(slot) ? slot : null;
    }

    static String apply(
            GenericInteractionCreateEvent origin,
            String userId,
            Game game,
            String key,
            @Nullable String value,
            List<String> problems) {
        return switch (key) {
            case "addCard" -> DeckRecipeService.addActionCard(game, value);
            case "removeCard" -> DeckRecipeService.removeActionCard(game, value);
            case "copies" -> {
                String[] parts = value.split("=");
                yield DeckRecipeService.setActionCardCopies(game, parts[0], NumberUtils.toInt(parts[1]));
            }
            case "addDeck" -> DeckRecipeService.addActionCardDeck(game, value);
            case "removeDeck" -> DeckRecipeService.removeActionCardDeck(game, value);
            case "clear" -> DeckRecipeService.clearActionCardRecipe(game);
            case "reset" -> {
                game.resetActionCardDeck(Mapper.getDeck(game.getAcDeckID()));
                yield "Action card deck reset; hands, discard and played cards cleared.";
            }
            case "switchDeck" -> {
                game.validateAndSetActionCardDeck(origin, Mapper.getDeck(value));
                yield "Action card base deck switched to `" + value + "`.";
            }
            case "reimport" ->
                DeckConfigImportService.applyConfigJson(
                        origin, game, DeckConfigImportService.exportDeckConfig(game, Set.of(Constants.AC_DECK)));
            case "panel" -> {
                DeckEditorPanel.postTo(game.getMainGameChannel(), game);
                yield null;
            }
            default -> applyPreset(origin, userId, game, key, slotOf(value), problems);
        };
    }

    private static String applyPreset(
            GenericInteractionCreateEvent origin,
            String userId,
            Game game,
            String key,
            Integer slot,
            List<String> problems) {
        UserDeckPresetService presets = UserDeckPresetService.getBean();
        if (!presets.isAvailable()) {
            problems.add("deck presets are unavailable (database disabled)");
            return null;
        }
        return switch (key) {
            case "savePreset" -> {
                presets.save(
                        userId, slot, PRESET_NAME, DeckConfigImportService.exportDeckConfig(game, Set.of(Constants.AC_DECK)));
                yield "Saved this game's action card deck to your preset slot " + slot + ".";
            }
            case "loadPreset" -> {
                Optional<UserDeckPreset> preset = presets.find(userId, slot);
                if (preset.isEmpty()) {
                    problems.add("preset slot " + slot + " is empty");
                    yield null;
                }
                yield DeckConfigImportService.applyConfigJson(
                        origin, game, preset.get().configJson());
            }
            default -> {
                if (!presets.delete(userId, slot)) problems.add("preset slot " + slot + " was already empty");
                yield "Deleted your preset slot " + slot + ".";
            }
        };
    }

    static String describeRecipe(Game game) {
        DeckRecipe recipe = game.getDeckRecipe(Constants.AC_DECK);
        if (recipe == null) return "none";
        List<String> parts = new ArrayList<>();
        addPart(parts, "addDecks", recipe.getAddDecks());
        addPart(parts, "addCards", recipe.getAddCards());
        addPart(parts, "removeCards", recipe.getRemoveCards());
        addPart(
                parts,
                "copies",
                recipe.getCopies().entrySet().stream().map(Map.Entry::toString).toList());
        if (recipe.getAllCopiesOrOne() > 1) parts.add("allCopies:" + recipe.getAllCopiesOrOne());
        return String.join(";", parts);
    }

    private static void addPart(List<String> parts, String label, List<String> ids) {
        if (!ids.isEmpty())
            parts.add(label + ":" + String.join(",", ids.stream().sorted().toList()));
    }
}
