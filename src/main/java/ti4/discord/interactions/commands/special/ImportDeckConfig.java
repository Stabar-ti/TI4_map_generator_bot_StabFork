package ti4.discord.interactions.commands.special;

import net.dv8tion.jda.api.entities.Message.Attachment;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import ti4.discord.interactions.commands.GameStateSubcommand;
import ti4.game.Game;
import ti4.helpers.Constants;
import ti4.helpers.FoWHelper;
import ti4.helpers.URLReaderHelper;
import ti4.message.MessageHelper;
import ti4.service.game.DeckConfigImportService;
import ti4.spring.service.userdeckpreset.UserDeckPresetService;

class ImportDeckConfig extends GameStateSubcommand {

    private static final String PRESET_NAME = "preset_name";

    ImportDeckConfig() {
        super(
                Constants.IMPORT_DECK_CONFIG,
                "Import a deck-set config (from the Deck-editor tool) into this game",
                true,
                false);
        addOptions(
                new OptionData(OptionType.ATTACHMENT, "file", "Deck config .json exported from the Deck-editor tool"),
                new OptionData(OptionType.STRING, "url", "URL to the deck config JSON (alternative to file)"),
                new OptionData(
                                OptionType.INTEGER,
                                Constants.DECK_PRESET_SLOT,
                                "Also save the imported decks to this preset slot")
                        .setAutoComplete(true)
                        .setMinValue(1)
                        .setMaxValue(UserDeckPresetService.MAX_SLOTS),
                new OptionData(OptionType.STRING, PRESET_NAME, "Name for the saved preset")
                        .setMaxLength(UserDeckPresetService.MAX_NAME_LENGTH));
    }

    @Override
    public void execute(SlashCommandInteractionEvent event) {
        Game game = getGame();
        if (game.isFowMode() && !FoWHelper.isGameMaster(event.getUser().getId(), game)) {
            MessageHelper.replyToMessage(event, "Only useable by GM in FoW");
            return;
        }

        OptionMapping fileOption = event.getOption("file");
        OptionMapping urlOption = event.getOption("url");
        String url;
        if (fileOption != null) {
            Attachment attachment = fileOption.getAsAttachment();
            if (!"json".equalsIgnoreCase(attachment.getFileExtension())) {
                MessageHelper.sendMessageToEventChannel(event, "Deck config must be a .json file.");
                return;
            }
            url = attachment.getUrl();
        } else if (urlOption != null) {
            url = urlOption.getAsString();
        } else {
            MessageHelper.sendMessageToEventChannel(event, "Provide either a `file` attachment or a `url`.");
            return;
        }

        String json = URLReaderHelper.readFromURL(url, event.getChannel());
        if (json == null) {
            // URLReaderHelper already reported the failure to the channel.
            return;
        }

        boolean imported = DeckConfigImportService.importDeckConfig(event, game, json);
        OptionMapping slotOption = event.getOption(Constants.DECK_PRESET_SLOT);
        if (imported && slotOption != null) {
            saveAsPreset(event, game, json, slotOption.getAsInt());
        }
    }

    private static void saveAsPreset(SlashCommandInteractionEvent event, Game game, String json, int slot) {
        UserDeckPresetService presets = UserDeckPresetService.getBean();
        if (!presets.isAvailable()) {
            MessageHelper.sendMessageToEventChannel(
                    event, "Not saved: deck presets are unavailable during database maintenance.");
            return;
        }
        String name = event.getOption(PRESET_NAME, "Imported decks", OptionMapping::getAsString);
        try {
            String preset =
                    DeckConfigImportService.exportDeckConfig(game, DeckConfigImportService.touchedSlotKeys(json));
            presets.save(event.getUser().getId(), slot, name, preset);
            MessageHelper.sendMessageToEventChannel(
                    event, "Saved the imported decks to your preset slot " + slot + " (" + name + ").");
        } catch (IllegalArgumentException e) {
            MessageHelper.sendMessageToEventChannel(event, "Not saved: " + e.getMessage());
        }
    }
}
