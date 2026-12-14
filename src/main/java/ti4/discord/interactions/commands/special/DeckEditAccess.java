package ti4.discord.interactions.commands.special;

import lombok.experimental.UtilityClass;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import ti4.game.Game;
import ti4.helpers.FoWHelper;
import ti4.message.MessageHelper;

@UtilityClass
class DeckEditAccess {

    static boolean refused(SlashCommandInteractionEvent event, Game game) {
        if (!game.isFowMode() || FoWHelper.isGameMaster(event.getUser().getId(), game)) return false;
        MessageHelper.replyToMessage(event, "Only useable by GM in FoW");
        return true;
    }
}
