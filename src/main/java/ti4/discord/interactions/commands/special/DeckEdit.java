package ti4.discord.interactions.commands.special;

import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import ti4.discord.interactions.commands.GameStateSubcommand;
import ti4.game.Game;
import ti4.helpers.Constants;
import ti4.message.MessageHelper;
import ti4.service.game.DeckEditorPanel;

class DeckEdit extends GameStateSubcommand {

    DeckEdit() {
        super(Constants.DECK_EDIT, "Open a panel to tick action cards in or out of this game's deck", true, false);
    }

    @Override
    public void execute(SlashCommandInteractionEvent event) {
        Game game = getGame();
        if (DeckEditAccess.refused(event, game)) return;
        DeckEditorPanel.post(event, game);
        if (game.isFowMode()) MessageHelper.replyToMessage(event, "Deck editor posted in the GM channel.");
    }

    @Override
    public boolean isSuspicious(SlashCommandInteractionEvent event) {
        return true;
    }
}
