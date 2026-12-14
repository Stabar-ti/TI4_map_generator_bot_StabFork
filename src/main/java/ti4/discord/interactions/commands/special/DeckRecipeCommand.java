package ti4.discord.interactions.commands.special;

import java.nio.charset.StandardCharsets;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.utils.FileUpload;
import ti4.discord.interactions.commands.GameStateSubcommand;
import ti4.game.Game;
import ti4.helpers.Constants;
import ti4.message.MessageHelper;
import ti4.service.game.DeckConfigImportService;
import ti4.service.game.DeckRecipeService;

class DeckRecipeCommand extends GameStateSubcommand {

    private static final String ACTION = "action";
    private static final String EXPORT = "export";
    private static final String CLEAR = "clear";

    DeckRecipeCommand() {
        super(Constants.DECK_RECIPE, "Show, export or clear the changes made to this game's decks", true, false);
        addOptions(new OptionData(OptionType.STRING, ACTION, "What to do")
                .setRequired(true)
                .addChoice("Show the changes", "show")
                .addChoice("Export the deck config as a file", EXPORT)
                .addChoice("Clear every change to the action card deck", CLEAR));
    }

    @Override
    public void execute(SlashCommandInteractionEvent event) {
        Game game = getGame();
        if (DeckEditAccess.refused(event, game)) return;

        switch (event.getOption(ACTION).getAsString()) {
            case EXPORT -> {
                byte[] json = DeckConfigImportService.exportDeckConfig(game).getBytes(StandardCharsets.UTF_8);
                MessageHelper.sendFileUploadToChannel(
                        event.getMessageChannel(), FileUpload.fromData(json, game.getName() + "_decks.json"));
            }
            case CLEAR -> MessageHelper.sendMessageToEventChannel(event, DeckRecipeService.clearActionCardRecipe(game));
            default -> MessageHelper.sendMessageToEventChannel(event, DeckRecipeService.describeActionCardDeck(game));
        }
    }

    @Override
    public boolean isSuspicious(SlashCommandInteractionEvent event) {
        return true;
    }
}
