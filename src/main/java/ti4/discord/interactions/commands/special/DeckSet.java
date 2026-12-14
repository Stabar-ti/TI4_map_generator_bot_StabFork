package ti4.discord.interactions.commands.special;

import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import ti4.discord.interactions.commands.GameStateSubcommand;
import ti4.game.Game;
import ti4.helpers.Constants;
import ti4.message.MessageHelper;
import ti4.service.game.DeckRecipeService;

class DeckSet extends GameStateSubcommand {

    private static final String ACTION = "action";
    private static final String ADD = "add";

    DeckSet() {
        super(Constants.DECK_SET, "Add or remove every card of another action card deck in this game", true, false);
        addOptions(
                new OptionData(OptionType.STRING, ACTION, "Add or remove the deck's cards")
                        .setRequired(true)
                        .addChoice("Add every card of the deck", ADD)
                        .addChoice("Remove every card of the deck", "remove"),
                new OptionData(OptionType.STRING, Constants.AC_DECK, "Action card deck")
                        .setRequired(true)
                        .setAutoComplete(true));
    }

    @Override
    public void execute(SlashCommandInteractionEvent event) {
        Game game = getGame();
        if (DeckEditAccess.refused(event, game)) return;

        String alias = event.getOption(Constants.AC_DECK).getAsString();
        String result = ADD.equals(event.getOption(ACTION).getAsString())
                ? DeckRecipeService.addActionCardDeck(game, alias)
                : DeckRecipeService.removeActionCardDeck(game, alias);
        MessageHelper.sendMessageToEventChannel(event, result);
    }

    @Override
    public boolean isSuspicious(SlashCommandInteractionEvent event) {
        return true;
    }
}
