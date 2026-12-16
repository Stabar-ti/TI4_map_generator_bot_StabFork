package ti4.discord.interactions.buttons.handlers.actioncards.acd2;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.experimental.UtilityClass;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import org.apache.commons.lang3.StringUtils;
import ti4.discord.interactions.buttons.Buttons;
import ti4.discord.interactions.routing.ButtonHandler;
import ti4.game.Game;
import ti4.game.Player;
import ti4.helpers.ButtonHelper;
import ti4.helpers.FoWHelper;
import ti4.helpers.UnusedCommanderHelper;
import ti4.i18n.Lang;
import ti4.i18n.Msg;
import ti4.i18n.Texts;
import ti4.message.MessageHelper;
import ti4.model.Mapper;

@UtilityClass
class BrokeredAllianceAcd2ButtonHandler {

    /** Shared with Alliance Rider so a purged alliance stays out of both cards' draws. */
    static final String PURGED_ALLIES_KEY = "allianceRiderPurgedAllies";

    private static final String REVEALED_KEY_PREFIX = "brokeredAllianceRevealed_";
    private static final String REFUSED_KEY_PREFIX = "brokeredAllianceRefused_";
    private static final String ALLOW_PREFIX = "brokeredAllianceAllow_";
    private static final String REFUSE_PREFIX = "brokeredAllianceRefuse_";
    private static final String OFFERED_COMMANDER_SEPARATOR = "|";

    @ButtonHandler("resolveBrokeredAlliance")
    public static void resolveBrokeredAlliance(Player player, Game game, ButtonInteractionEvent event) {
        ButtonHelper.deleteMessage(event);
        List<Button> paymentButtons = ButtonHelper.getExhaustButtonsWithTG(game, player, "inf");
        paymentButtons.add(Buttons.doneExhaustingPlanetsSpitItOut(Lang.of(game)));
        MessageHelper.sendMessageToChannelWithButtons(
                player.getCorrectChannel(),
                Texts.getBean()
                        .build(
                                Msg.of("ac.effect.spend").with("player", player.getRepresentationUnfogged()),
                                Lang.of(game)),
                paymentButtons);
        MessageHelper.sendMessageToChannelWithButtons(
                player.getCorrectChannel(),
                Texts.getBean()
                        .build(
                                Msg.of("ac.effect.reveal").with("player", player.getRepresentationUnfogged()),
                                Lang.of(game)),
                List.of(Buttons.green(
                        player.factionButtonChecker() + "brokeredAllianceReveal",
                        Msg.of("ac.effect.reveal.button"),
                        Lang.of(game))));
    }

    @ButtonHandler("brokeredAllianceReveal")
    public static void revealBrokeredAlliance(Player player, Game game, ButtonInteractionEvent event) {
        String commander = UnusedCommanderHelper.getUnusedCommander(game, purgedAllies(game));
        ButtonHelper.deleteMessage(event);
        if (commander.isBlank()) {
            MessageHelper.sendMessageToChannel(
                    player.getCorrectChannel(),
                    Msg.of("ac.effect.noAlliance").with("card", "_Brokered Alliance_"),
                    game);
            return;
        }
        game.setStoredValue(REVEALED_KEY_PREFIX + player.getFaction(), commander);
        game.setStoredValue(REFUSED_KEY_PREFIX + player.getFaction(), "");

        List<Player> others =
                game.getRealPlayers().stream().filter(other -> other != player).toList();
        MessageHelper.sendMessageToChannelWithEmbed(
                game.getActionsChannel(),
                Texts.getBean()
                        .build(
                                Msg.of("ac.effect.revealed").with("player", player.getRepresentationNoPing()),
                                Lang.of(game)),
                Mapper.getLeader(commander).getRepresentationEmbed(false, true, false, false, false, Lang.of(game)));
        if (others.isEmpty()) {
            purgeAndGainTokens(player, game, commander);
            return;
        }
        if (game.isFowMode()) {
            others.forEach(other -> askPermissionPrivately(game, player, other, commander));
            return;
        }
        askPermissionPublicly(game, player, others);
    }

    private static void askPermissionPublicly(Game game, Player player, List<Player> others) {
        List<Button> buttons = new ArrayList<>();
        for (Player other : others) {
            buttons.addAll(permissionButtons(
                    game,
                    player.getFaction(),
                    other,
                    Msg.of("ac.effect.allow.button").with("name", other.getFlexibleDisplayName()),
                    Msg.of("ac.effect.refuse.button").with("name", other.getFlexibleDisplayName())));
        }
        MessageHelper.sendMessageToChannelWithButtons(
                game.getActionsChannel(),
                Texts.getBean()
                        .build(
                                Msg.of("ac.effect.permission").with("player", player.getRepresentationNoPing()),
                                Lang.of(game)),
                buttons);
    }

    private static void askPermissionPrivately(Game game, Player player, Player other, String commander) {
        String offer = FoWHelper.factionOrColorForButtonId(player) + OFFERED_COMMANDER_SEPARATOR + commander;
        MessageHelper.sendMessageToChannelWithButtons(
                other.getCorrectChannel(),
                Texts.getBean()
                        .build(
                                Msg.of("ac.effect.permissionFog")
                                        .with("target", other.getRepresentationUnfogged())
                                        .with("player", player.getRepresentationNoPing())
                                        .with(
                                                "leader",
                                                Mapper.getLeader(commander).getName()),
                                Lang.of(game)),
                permissionButtons(
                        game,
                        offer,
                        other,
                        Msg.of("ac.effect.allowPrivate.button"),
                        Msg.of("ac.effect.refusePrivate.button")));
    }

    private static List<Button> permissionButtons(
            Game game, String offer, Player other, Msg allowLabel, Msg refuseLabel) {
        return List.of(
                Buttons.green(other.factionButtonChecker() + ALLOW_PREFIX + offer, allowLabel, Lang.of(game)),
                Buttons.red(other.factionButtonChecker() + REFUSE_PREFIX + offer, refuseLabel, Lang.of(game)));
    }

    private static boolean isPrivateOffer(String offer) {
        return offer.contains(OFFERED_COMMANDER_SEPARATOR);
    }

    private static Player getActingPlayer(Game game, String offer) {
        return game.getPlayerFromColorOrFaction(StringUtils.substringBefore(offer, OFFERED_COMMANDER_SEPARATOR));
    }

    private static boolean isStillOpen(String offer, String revealedCommander) {
        if (revealedCommander.isBlank()) return false;
        return !isPrivateOffer(offer)
                || StringUtils.substringAfter(offer, OFFERED_COMMANDER_SEPARATOR)
                        .equals(revealedCommander);
    }

    private static void closeResolvedOffer(ButtonInteractionEvent event, Game game) {
        ButtonHelper.deleteMessage(event);
        MessageHelper.sendEphemeralMessageToEventChannel(event, Msg.of("ac.effect.permissionClosed"), game);
    }

    @ButtonHandler(ALLOW_PREFIX)
    public static void allowBrokeredAlliance(Player player, Game game, ButtonInteractionEvent event, String buttonID) {
        String offer = buttonID.substring(ALLOW_PREFIX.length());
        Player acting = getActingPlayer(game, offer);
        if (acting == null || acting == player) return;
        String commander = game.getStoredValue(REVEALED_KEY_PREFIX + acting.getFaction());
        if (!isStillOpen(offer, commander)) {
            closeResolvedOffer(event, game);
            return;
        }
        clearState(game, acting);
        ButtonHelper.deleteMessage(event);

        acting.addLeader(commander);
        game.addFakeCommander(commander);
        acting.getLeader(commander).ifPresent(leader -> leader.setLocked(false));
        MessageHelper.sendMessageToChannel(
                game.getActionsChannel(),
                Texts.getBean()
                        .build(
                                Msg.of("ac.effect.allowed")
                                        .with("player", player.getRepresentationNoPing())
                                        .with("acting", acting.getRepresentationNoPing())
                                        .with(
                                                "leader",
                                                Mapper.getLeader(commander).getName()),
                                Lang.of(game)));
    }

    @ButtonHandler(REFUSE_PREFIX)
    public static void refuseBrokeredAlliance(Player player, Game game, ButtonInteractionEvent event, String buttonID) {
        String offer = buttonID.substring(REFUSE_PREFIX.length());
        Player acting = getActingPlayer(game, offer);
        if (acting == null || acting == player) return;
        String commander = game.getStoredValue(REVEALED_KEY_PREFIX + acting.getFaction());
        if (!isStillOpen(offer, commander)) {
            closeResolvedOffer(event, game);
            return;
        }

        Set<String> refused = new LinkedHashSet<>(split(game.getStoredValue(REFUSED_KEY_PREFIX + acting.getFaction())));
        refused.add(player.getFaction());
        game.setStoredValue(REFUSED_KEY_PREFIX + acting.getFaction(), String.join(",", refused));
        MessageHelper.sendMessageToChannel(
                game.getActionsChannel(),
                Texts.getBean()
                        .build(
                                Msg.of("ac.effect.refused").with("player", player.getRepresentationNoPing()),
                                Lang.of(game)));

        boolean everyoneRefused = game.getRealPlayers().stream()
                .filter(other -> other != acting)
                .allMatch(other -> refused.contains(other.getFaction()));
        if (everyoneRefused || isPrivateOffer(offer)) ButtonHelper.deleteMessage(event);
        if (everyoneRefused) {
            clearState(game, acting);
            purgeAndGainTokens(acting, game, commander);
        }
    }

    private static void purgeAndGainTokens(Player player, Game game, String commander) {
        Set<String> purged = purgedAllies(game);
        purged.add(commander);
        game.setStoredValue(PURGED_ALLIES_KEY, String.join(",", purged));
        MessageHelper.sendMessageToChannel(
                game.getActionsChannel(),
                Texts.getBean()
                        .build(
                                Msg.of("ac.effect.purged")
                                        .with(
                                                "leader",
                                                Mapper.getLeader(commander).getName()),
                                Lang.of(game)));
        MessageHelper.sendMessageToChannelWithButtons(
                player.getCorrectChannel(),
                Texts.getBean()
                        .build(
                                Msg.of("ac.effect.tokens")
                                        .with("player", player.getRepresentationUnfogged())
                                        .with("tokens", player.getCCRepresentation()),
                                Lang.of(game)),
                ButtonHelper.getGainCCButtons(player));
    }

    private static void clearState(Game game, Player acting) {
        game.setStoredValue(REVEALED_KEY_PREFIX + acting.getFaction(), "");
        game.setStoredValue(REFUSED_KEY_PREFIX + acting.getFaction(), "");
    }

    static Set<String> purgedAllies(Game game) {
        return new LinkedHashSet<>(split(game.getStoredValue(PURGED_ALLIES_KEY)));
    }

    private static List<String> split(String stored) {
        if (stored == null || stored.isBlank()) return new ArrayList<>();
        return new ArrayList<>(Arrays.asList(stored.split(",")));
    }
}
