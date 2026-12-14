package ti4.discord.interactions.commands.special;

import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import ti4.discord.interactions.commands.GameStateSubcommand;
import ti4.game.Game;
import ti4.helpers.Constants;
import ti4.message.MessageHelper;
import ti4.model.DeckRecipe;
import ti4.service.game.DeckRecipeService;

class DeckCard extends GameStateSubcommand {

    private static final String ACTION = "action";
    private static final String ADD = "add";
    private static final String REMOVE = "remove";
    private static final String COPIES = "copies";

    DeckCard() {
        super(Constants.DECK_CARD, "Add or remove one action card in this game's deck, or set its copies", true, false);
        addOptions(
                new OptionData(OptionType.STRING, ACTION, "What to do with the card")
                        .setRequired(true)
                        .addChoice("Add to the deck", ADD)
                        .addChoice("Remove every printing from the deck", REMOVE)
                        .addChoice("Set the number of copies", COPIES),
                new OptionData(OptionType.STRING, Constants.AC_ID, "Action card")
                        .setRequired(true)
                        .setAutoComplete(true),
                new OptionData(OptionType.INTEGER, Constants.COUNT, "Total copies of the card (for copies)")
                        .setMinValue(1)
                        .setMaxValue(DeckRecipe.MAX_COPIES));
    }

    @Override
    public void execute(SlashCommandInteractionEvent event) {
        Game game = getGame();
        if (DeckEditAccess.refused(event, game)) return;

        String cardId = event.getOption(Constants.AC_ID).getAsString();
        String result = switch (event.getOption(ACTION).getAsString()) {
            case ADD -> DeckRecipeService.addActionCard(game, cardId);
            case REMOVE -> DeckRecipeService.removeActionCard(game, cardId);
            default -> {
                int count = event.getOption(Constants.COUNT, 0, OptionMapping::getAsInt);
                yield count < 1
                        ? "Give a `count` to set the copies."
                        : DeckRecipeService.setActionCardCopies(game, cardId, count);
            }
        };
        MessageHelper.sendMessageToEventChannel(event, result);
    }

    @Override
    public boolean isSuspicious(SlashCommandInteractionEvent event) {
        return true;
    }
}
