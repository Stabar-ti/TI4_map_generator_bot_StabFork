package ti4.service.game;

import net.dv8tion.jda.api.events.interaction.GenericInteractionCreateEvent;
import ti4.discord.interactions.routing.HandlerGuard;
import ti4.game.Game;
import ti4.helpers.FoWHelper;
import ti4.message.componentsV2.ComponentPanel;

final class DeckEditorPanelGuard implements HandlerGuard {

    @Override
    public boolean allows(GenericInteractionCreateEvent event, Game game) {
        if (game == null) {
            ComponentPanel.tell(event, "This deck editor only works in its game's channels.");
            return false;
        }
        if (game.isFowMode() && !FoWHelper.isGameMaster(event.getUser().getId(), game)) {
            ComponentPanel.tell(event, "Only a GM can edit the decks of a Fog of War game.");
            return false;
        }
        return true;
    }
}
