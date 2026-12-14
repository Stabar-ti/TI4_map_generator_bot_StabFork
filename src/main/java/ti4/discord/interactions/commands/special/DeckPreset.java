package ti4.discord.interactions.commands.special;

import java.util.Optional;
import java.util.Set;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import ti4.discord.interactions.commands.GameStateSubcommand;
import ti4.game.Game;
import ti4.helpers.Constants;
import ti4.message.MessageHelper;
import ti4.service.game.DeckConfigImportService;
import ti4.spring.service.userdeckpreset.UserDeckPreset;
import ti4.spring.service.userdeckpreset.UserDeckPresetService;

class DeckPreset extends GameStateSubcommand {

    private static final String ACTION = "action";
    private static final String SAVE = "save";
    private static final String NAME = "name";

    DeckPreset() {
        super(
                Constants.DECK_PRESET,
                "Save this game's action card deck to one of your preset slots, or load a preset",
                true,
                false);
        addOptions(
                new OptionData(OptionType.STRING, ACTION, "Save or load")
                        .setRequired(true)
                        .addChoice("Save this game's action card deck to the slot", SAVE)
                        .addChoice("Load the slot into this game", "load"),
                new OptionData(OptionType.INTEGER, Constants.DECK_PRESET_SLOT, "Your preset slot")
                        .setRequired(true)
                        .setAutoComplete(true)
                        .setMinValue(1)
                        .setMaxValue(UserDeckPresetService.MAX_SLOTS),
                new OptionData(OptionType.STRING, NAME, "Name for the preset (when saving)")
                        .setMaxLength(UserDeckPresetService.MAX_NAME_LENGTH));
    }

    @Override
    public void execute(SlashCommandInteractionEvent event) {
        Game game = getGame();
        if (DeckEditAccess.refused(event, game)) return;
        UserDeckPresetService presets = UserDeckPresetService.getBean();
        if (!presets.isAvailable()) {
            MessageHelper.sendMessageToEventChannel(event, "Deck presets are unavailable during database maintenance.");
            return;
        }

        String userId = event.getUser().getId();
        int slot = event.getOption(Constants.DECK_PRESET_SLOT).getAsInt();
        if (SAVE.equals(event.getOption(ACTION).getAsString())) {
            String name = event.getOption(NAME, game.getName() + " action cards", OptionMapping::getAsString);
            try {
                presets.save(
                        userId, slot, name, DeckConfigImportService.exportDeckConfig(game, Set.of(Constants.AC_DECK)));
                MessageHelper.sendMessageToEventChannel(
                        event, "Saved this game's action card deck to your preset slot " + slot + " (" + name + ").");
            } catch (IllegalArgumentException e) {
                MessageHelper.sendMessageToEventChannel(event, e.getMessage());
            }
            return;
        }

        Optional<UserDeckPreset> preset = presets.find(userId, slot);
        if (preset.isEmpty()) {
            MessageHelper.sendMessageToEventChannel(event, "Your preset slot " + slot + " is empty.");
            return;
        }
        DeckConfigImportService.importDeckConfig(event, game, preset.get().configJson());
    }

    @Override
    public boolean isSuspicious(SlashCommandInteractionEvent event) {
        return true;
    }
}
