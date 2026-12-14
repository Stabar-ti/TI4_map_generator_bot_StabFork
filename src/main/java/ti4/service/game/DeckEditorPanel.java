package ti4.service.game;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.experimental.UtilityClass;
import net.dv8tion.jda.api.components.MessageTopLevelComponent;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.container.ContainerChildComponent;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.selections.SelectMenu;
import net.dv8tion.jda.api.components.selections.SelectOption;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.components.textdisplay.TextDisplay;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.entities.channel.middleman.MessageChannel;
import net.dv8tion.jda.api.events.interaction.GenericInteractionCreateEvent;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;
import net.dv8tion.jda.api.modals.Modal;
import org.apache.commons.collections4.ListUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.function.Consumers;
import ti4.discord.interactions.buttons.Buttons;
import ti4.discord.interactions.routing.ButtonHandler;
import ti4.discord.interactions.routing.GuardedBy;
import ti4.discord.interactions.routing.ModalHandler;
import ti4.discord.interactions.routing.SelectionHandler;
import ti4.game.Game;
import ti4.helpers.Constants;
import ti4.logging.BotLogger;
import ti4.message.componentsV2.ComponentPanel;
import ti4.message.componentsV2.PanelForms;
import ti4.message.componentsV2.PanelView;
import ti4.model.ActionCardModel;
import ti4.model.DeckModel;
import ti4.model.Mapper;
import ti4.model.Source.ComponentSource;
import ti4.service.fow.GMService;

@UtilityClass
@GuardedBy(DeckEditorPanelGuard.class)
public class DeckEditorPanel {

    private static final String SOURCE_SELECT = "deckEdSource";
    private static final String CARDS_PREFIX = "deckEdCards_";
    private static final String PAGE_PREFIX = "deckEdPage_";
    private static final String ADD_ALL_PREFIX = "deckEdAddAll_";
    private static final String REMOVE_ALL_PREFIX = "deckEdRemoveAll_";
    private static final String COPIES_PREFIX = "deckEdCopies~MDL_";
    private static final String COPIES_RESOLVE = "deckEdCopiesSet_";
    private static final String COPIES_FIELD = "copies";
    private static final String CLEAR_PREFIX = "deckEdClear_";
    private static final String CLEAR_CONFIRM_PREFIX = "deckEdClearYes_";
    private static final String REFRESH_PREFIX = "deckEdRefresh_";
    private static final int MENUS_PER_PAGE = 5;
    private static final int MAX_COPIES_TEXT = 4000;
    private static final Pattern COPIES_LINE = Pattern.compile("^(.+?)\\s*[x×*]\\s*(\\d+)$", Pattern.CASE_INSENSITIVE);

    record CardGroup(String name, List<String> ids) {
        String key() {
            return ids.getFirst();
        }
    }

    private record SourceTally(ComponentSource source, int inDeck, int total) {}

    public static void post(GenericInteractionCreateEvent event, Game game) {
        MessageChannel channel = game.isFowMode() ? GMService.getGMChannel(game) : event.getMessageChannel();
        postTo(channel == null ? event.getMessageChannel() : channel, game);
    }

    public static void postTo(MessageChannel channel, Game game) {
        ComponentPanel.post(channel, build(game, defaultSource(game), 0, null, false));
    }

    private static void show(
            GenericInteractionCreateEvent event, Game game, ComponentSource source, int page, String notice) {
        ComponentPanel.show(event, build(game, source, page, notice, false));
    }

    static List<MessageTopLevelComponent> build(
            Game game, ComponentSource source, int requestedPage, String notice, boolean confirmClear) {
        Set<String> inDeck = DeckRecipeService.actionCardBaseIdsInDeck(game);
        Map<String, Integer> printingsInDeck = printingsInDeck(game);
        List<CardGroup> groups = groups(source);
        int pages = ComponentPanel.pageCount(groups.size(), MENUS_PER_PAGE);
        int page = Math.clamp(requestedPage, 0, pages - 1);
        String state = source.name() + "_" + page;

        List<ContainerChildComponent> body = new ArrayList<>();
        body.add(TextDisplay.of(deckSummary(game, inDeck)));
        long sourceInDeck = groups.stream()
                .filter(group -> countIn(group, printingsInDeck) > 0)
                .count();
        body.add(TextDisplay.of("### " + source.prettyName() + ": " + sourceInDeck + " of " + groups.size()
                + " cards in the deck\n-# Tick a card to put it in the deck, untick it to take every printing of it out."
                + " Cards in players' hands stay there until played."));

        List<ActionRow> controls = new ArrayList<>();
        controls.addAll(sourceSelects(source, inDeck));
        List<SelectOption> options =
                groups.stream().map(group -> cardOption(group, printingsInDeck)).toList();
        controls.addAll(ComponentPanel.multiSelectPages(
                CARDS_PREFIX + source.name() + "_", options, page, MENUS_PER_PAGE, "Cards"));

        List<Button> sourceButtons = new ArrayList<>();
        sourceButtons.add(Buttons.green(ADD_ALL_PREFIX + state, "Add all of this set"));
        sourceButtons.add(Buttons.red(REMOVE_ALL_PREFIX + state, "Remove all of this set"));
        sourceButtons.addAll(ComponentPanel.pageButtons(
                target -> PAGE_PREFIX + source.name() + "_" + target, page, pages, "◀ Previous", "More ▶"));
        controls.add(ActionRow.of(sourceButtons));
        if (confirmClear) {
            controls.add(ComponentPanel.confirmRow(
                    Buttons.red(CLEAR_CONFIRM_PREFIX + state, "Yes, clear every change"), REFRESH_PREFIX + state));
        } else {
            controls.add(ActionRow.of(
                    Buttons.blue(COPIES_PREFIX + state, "Extra copies..."),
                    Buttons.gray(CLEAR_PREFIX + state, "Clear all changes"),
                    Buttons.gray(REFRESH_PREFIX + state, "Refresh")));
        }
        return ComponentPanel.compose("## Action card deck editor", notice, PanelView.of(body, controls), List.of());
    }

    private static String deckSummary(Game game, Set<String> inDeck) {
        StringBuilder text =
                new StringBuilder("**Base deck:** ").append(DeckRecipeService.baseActionCardDeckName(game));
        text.append(game.getDeckRecipe(Constants.AC_DECK) == null ? " (unchanged)" : " (customised)");
        text.append(" · **").append(game.getActionCardFullDeckSize()).append(" cards**");
        List<String> tallies = tallies(inDeck).stream()
                .filter(tally -> tally.inDeck() > 0)
                .map(tally -> tally.source().prettyName() + " " + tally.inDeck() + "/" + tally.total())
                .toList();
        if (!tallies.isEmpty()) text.append("\n-# ").append(String.join(" · ", tallies));
        Map<String, Integer> copies = DeckRecipeService.actionCardCopies(game);
        if (!copies.isEmpty()) text.append("\n-# Extra copies: ").append(copiesText(game, copies, ", "));
        return text.toString();
    }

    private static List<ActionRow> sourceSelects(ComponentSource selected, Set<String> inDeck) {
        List<List<SourceTally>> chunks = ListUtils.partition(tallies(inDeck), SelectMenu.OPTIONS_MAX_AMOUNT);
        List<ActionRow> rows = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            List<SelectOption> options = chunks.get(i).stream()
                    .map(tally -> SelectOption.of(
                                    StringUtils.abbreviate(tally.source().prettyName(), SelectOption.LABEL_MAX_LENGTH),
                                    tally.source().name())
                            .withDescription(tally.inDeck() + " of " + tally.total() + " cards in the deck")
                            .withDefault(tally.source() == selected))
                    .toList();
            rows.add(ActionRow.of(StringSelectMenu.create(i == 0 ? SOURCE_SELECT : SOURCE_SELECT + "_" + i)
                    .setPlaceholder(i == 0 ? "Card set" : "More card sets")
                    .addOptions(options)
                    .setRequiredRange(1, 1)
                    .build()));
        }
        return rows;
    }

    private static SelectOption cardOption(CardGroup group, Map<String, Integer> printingsInDeck) {
        int in = countIn(group, printingsInDeck);
        String description = group.ids().size() > 1
                ? in + " of " + group.ids().size() + " printings in the deck"
                : in > 1 ? in + " copies in the deck" : in == 1 ? "In the deck" : "Not in the deck";
        return SelectOption.of(StringUtils.abbreviate(group.name(), SelectOption.LABEL_MAX_LENGTH), group.key())
                .withDescription(description)
                .withDefault(in > 0);
    }

    private static List<SourceTally> tallies(Set<String> inDeck) {
        Map<ComponentSource, int[]> counts = new HashMap<>();
        for (ActionCardModel card : Mapper.getActionCards().values()) {
            if (card.getSource() == null || !isBaseId(card.getAlias())) continue;
            int[] count = counts.computeIfAbsent(card.getSource(), _ -> new int[2]);
            count[1]++;
            if (inDeck.contains(card.getAlias())) count[0]++;
        }
        return counts.entrySet().stream()
                .map(entry -> new SourceTally(entry.getKey(), entry.getValue()[0], entry.getValue()[1]))
                .sorted(Comparator.comparingInt(SourceTally::inDeck)
                        .reversed()
                        .thenComparing(tally -> tally.source().prettyName()))
                .toList();
    }

    private static ComponentSource defaultSource(Game game) {
        return tallies(DeckRecipeService.actionCardBaseIdsInDeck(game))
                .getFirst()
                .source();
    }

    private static List<CardGroup> groups(ComponentSource source) {
        Map<String, List<String>> idsByName = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (ActionCardModel card : Mapper.getActionCards().values()) {
            if (card.getSource() != source || !isBaseId(card.getAlias())) continue;
            idsByName.computeIfAbsent(card.getName(), _ -> new ArrayList<>()).add(card.getAlias());
        }
        List<CardGroup> groups = new ArrayList<>();
        idsByName.forEach((name, ids) ->
                groups.add(new CardGroup(name, ids.stream().sorted().toList())));
        return groups;
    }

    private static boolean isBaseId(String id) {
        return DeckRecipeResolver.baseId(id).equals(id);
    }

    private static Map<String, Integer> printingsInDeck(Game game) {
        Map<String, Integer> counts = new HashMap<>();
        DeckModel deck = game.getActionCardDeckModel();
        if (deck == null) return counts;
        for (String id : deck.getCardIDs()) counts.merge(DeckRecipeResolver.baseId(id), 1, Integer::sum);
        return counts;
    }

    private static int countIn(CardGroup group, Map<String, Integer> printingsInDeck) {
        return group.ids().stream()
                .mapToInt(id -> printingsInDeck.getOrDefault(id, 0))
                .sum();
    }

    @SelectionHandler(value = SOURCE_SELECT, save = false)
    static void pickSource(StringSelectInteractionEvent event, Game game) {
        show(event, game, sourceOf(event.getValues().getFirst()), 0, null);
    }

    @SelectionHandler(CARDS_PREFIX)
    static void pickCards(StringSelectInteractionEvent event, Game game, String menuID) {
        String tail = menuID.substring(CARDS_PREFIX.length());
        ComponentSource source = sourceOf(tail.substring(0, tail.lastIndexOf('_')));
        int menuIndex = nonNegative(tail.substring(tail.lastIndexOf('_') + 1));
        List<List<CardGroup>> menus = ListUtils.partition(groups(source), SelectMenu.OPTIONS_MAX_AMOUNT);
        if (menuIndex >= menus.size()) {
            show(event, game, source, 0, "That card list is out of date. Here is the current one.");
            return;
        }
        Set<String> shownTicked = event.getSelectMenu().getOptions().stream()
                .filter(SelectOption::isDefault)
                .map(SelectOption::getValue)
                .collect(Collectors.toSet());
        List<String> add = new ArrayList<>();
        List<String> remove = new ArrayList<>();
        changedGroups(menus.get(menuIndex), shownTicked, Set.copyOf(event.getValues()), add, remove);
        String notice = DeckRecipeService.changeActionCards(game, add, remove);
        show(event, game, source, menuIndex / MENUS_PER_PAGE, notice);
    }

    static void changedGroups(
            List<CardGroup> groups, Set<String> shownTicked, Set<String> ticked, List<String> add, List<String> remove) {
        for (CardGroup group : groups) {
            boolean wasTicked = shownTicked.contains(group.key());
            boolean nowTicked = ticked.contains(group.key());
            if (nowTicked && !wasTicked) add.addAll(group.ids());
            if (!nowTicked && wasTicked) remove.addAll(group.ids());
        }
    }

    @ButtonHandler(value = PAGE_PREFIX, save = false)
    static void page(ButtonInteractionEvent event, Game game, String buttonID) {
        showState(event, game, buttonID.substring(PAGE_PREFIX.length()), null);
    }

    @ButtonHandler(value = REFRESH_PREFIX, save = false)
    static void refresh(ButtonInteractionEvent event, Game game, String buttonID) {
        showState(event, game, buttonID.substring(REFRESH_PREFIX.length()), null);
    }

    @ButtonHandler(ADD_ALL_PREFIX)
    static void addAll(ButtonInteractionEvent event, Game game, String buttonID) {
        String state = buttonID.substring(ADD_ALL_PREFIX.length());
        List<String> ids = allIds(sourceOfState(state));
        showState(event, game, state, DeckRecipeService.changeActionCards(game, ids, List.of()));
    }

    @ButtonHandler(REMOVE_ALL_PREFIX)
    static void removeAll(ButtonInteractionEvent event, Game game, String buttonID) {
        String state = buttonID.substring(REMOVE_ALL_PREFIX.length());
        List<String> ids = allIds(sourceOfState(state));
        showState(event, game, state, DeckRecipeService.changeActionCards(game, List.of(), ids));
    }

    @ButtonHandler(value = CLEAR_PREFIX, save = false)
    static void askClear(ButtonInteractionEvent event, Game game, String buttonID) {
        String state = buttonID.substring(CLEAR_PREFIX.length());
        ComponentPanel.show(
                event,
                build(
                        game,
                        sourceOfState(state),
                        pageOfState(state),
                        "Clear every change to the action card deck?",
                        true));
    }

    @ButtonHandler(CLEAR_CONFIRM_PREFIX)
    static void clear(ButtonInteractionEvent event, Game game, String buttonID) {
        showState(
                event,
                game,
                buttonID.substring(CLEAR_CONFIRM_PREFIX.length()),
                DeckRecipeService.clearActionCardRecipe(game));
    }

    @ButtonHandler(value = COPIES_PREFIX, save = false)
    static void openCopies(ButtonInteractionEvent event, Game game, String buttonID) {
        String state = buttonID.substring(COPIES_PREFIX.length());
        TextInput.Builder input = TextInput.create(COPIES_FIELD, TextInputStyle.PARAGRAPH)
                .setRequired(false)
                .setMaxLength(MAX_COPIES_TEXT)
                .setPlaceholder("Assassin x3\nsabo1 x2");
        String current = copiesText(game, DeckRecipeService.actionCardCopies(game), "\n");
        if (!current.isEmpty()) input.setValue(current);
        Modal modal = Modal.create(COPIES_RESOLVE + state, "Extra copies")
                .addComponents(
                        TextDisplay.of("One card per line with its total copies (1 to 3), by name or id."
                                + " A card left out goes back to a single copy. Use the id when a name has"
                                + " several printings, like Sabotage (sabo1 to sabo4)."),
                        Label.of("Cards and copies", input.build()))
                .build();
        event.replyModal(modal).queue(Consumers.nop(), BotLogger::catchRestError);
    }

    @ModalHandler(COPIES_RESOLVE)
    static void setCopies(ModalInteractionEvent event, Game game, String modalID) {
        String state = modalID.substring(COPIES_RESOLVE.length());
        List<String> problems = new ArrayList<>();
        Map<String, Integer> copies = parseCopies(game, PanelForms.value(event, COPIES_FIELD), problems);
        String notice = DeckRecipeService.setAllActionCardCopies(game, copies);
        if (!problems.isEmpty()) notice += "\nSkipped: " + String.join("; ", problems);
        showState(event, game, state, notice);
    }

    static Map<String, Integer> parseCopies(Game game, String text, List<String> problems) {
        Set<String> inDeck = DeckRecipeService.actionCardBaseIdsInDeck(game);
        Map<String, Integer> copies = new LinkedHashMap<>();
        for (String rawLine : text.split("\\R")) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;
            Matcher matcher = COPIES_LINE.matcher(line);
            if (!matcher.matches()) {
                problems.add("`" + line + "` needs a count, like `Assassin x3`");
                continue;
            }
            String baseId = copyTarget(matcher.group(1).trim(), inDeck, problems);
            if (baseId != null) copies.put(baseId, nonNegative(matcher.group(2)));
        }
        return copies;
    }

    private static String copyTarget(String token, Set<String> inDeck, List<String> problems) {
        String id = token.toLowerCase(Locale.ROOT);
        if (inDeck.contains(id)) return id;
        List<String> byName = inDeck.stream()
                .filter(Mapper::isValidActionCard)
                .filter(cardId -> Mapper.getActionCard(cardId).getName().equalsIgnoreCase(token))
                .sorted()
                .toList();
        if (byName.size() == 1) return byName.getFirst();
        problems.add(
                byName.isEmpty()
                        ? "`" + token + "` is not in the deck"
                        : "`" + token + "` has several printings (" + String.join(", ", byName) + "): use one id");
        return null;
    }

    private static String copiesText(Game game, Map<String, Integer> copies, String separator) {
        Set<String> inDeck = DeckRecipeService.actionCardBaseIdsInDeck(game);
        List<String> lines = new ArrayList<>();
        copies.forEach((baseId, count) -> lines.add(copyLabel(baseId, inDeck) + " x" + count));
        return String.join(separator, lines);
    }

    private static String copyLabel(String baseId, Set<String> inDeck) {
        if (!Mapper.isValidActionCard(baseId)) return baseId;
        String name = Mapper.getActionCard(baseId).getName();
        long sameName = inDeck.stream()
                .filter(Mapper::isValidActionCard)
                .filter(id -> Mapper.getActionCard(id).getName().equals(name))
                .count();
        return sameName == 1 ? name : baseId;
    }

    private static List<String> allIds(ComponentSource source) {
        return groups(source).stream().flatMap(group -> group.ids().stream()).toList();
    }

    private static void showState(GenericInteractionCreateEvent event, Game game, String state, String notice) {
        show(event, game, sourceOfState(state), pageOfState(state), notice);
    }

    private static ComponentSource sourceOfState(String state) {
        return sourceOf(state.substring(0, state.lastIndexOf('_')));
    }

    private static int pageOfState(String state) {
        return nonNegative(state.substring(state.lastIndexOf('_') + 1));
    }

    private static ComponentSource sourceOf(String name) {
        try {
            return ComponentSource.valueOf(name);
        } catch (IllegalArgumentException e) {
            return ComponentSource.pok;
        }
    }

    private static int nonNegative(String raw) {
        Integer value = PanelForms.parseInt(raw);
        return value == null || value < 0 ? 0 : value;
    }
}
