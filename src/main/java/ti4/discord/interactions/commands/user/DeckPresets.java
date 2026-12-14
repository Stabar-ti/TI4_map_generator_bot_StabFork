package ti4.discord.interactions.commands.user;

import java.util.List;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import ti4.discord.interactions.commands.Subcommand;
import ti4.helpers.Constants;
import ti4.message.MessageHelper;
import ti4.spring.service.userdeckpreset.UserDeckPreset;
import ti4.spring.service.userdeckpreset.UserDeckPresetService;

class DeckPresets extends Subcommand {

    private static final String ACTION = "action";
    private static final String DELETE = "delete";

    DeckPresets() {
        super(Constants.DECK_PRESETS, "List or delete your saved deck presets");
        addOptions(
                new OptionData(OptionType.STRING, ACTION, "List or delete")
                        .setRequired(true)
                        .addChoice("List your presets", "list")
                        .addChoice("Delete a preset", DELETE),
                new OptionData(OptionType.INTEGER, Constants.DECK_PRESET_SLOT, "Your preset slot (when deleting)")
                        .setAutoComplete(true)
                        .setMinValue(1)
                        .setMaxValue(UserDeckPresetService.MAX_SLOTS));
    }

    @Override
    public void execute(SlashCommandInteractionEvent event) {
        UserDeckPresetService presets = UserDeckPresetService.getBean();
        if (!presets.isAvailable()) {
            MessageHelper.sendMessageToEventChannel(event, "Deck presets are unavailable during database maintenance.");
            return;
        }
        String userId = event.getUser().getId();
        if (DELETE.equals(event.getOption(ACTION).getAsString())) {
            OptionMapping slotOption = event.getOption(Constants.DECK_PRESET_SLOT);
            if (slotOption == null) {
                MessageHelper.sendMessageToEventChannel(event, "Pick the preset slot to delete.");
                return;
            }
            int slot = slotOption.getAsInt();
            String reply = presets.delete(userId, slot)
                    ? "Deleted your deck preset in slot " + slot + "."
                    : "Your preset slot " + slot + " is already empty.";
            MessageHelper.sendMessageToEventChannel(event, reply);
            return;
        }
        MessageHelper.sendMessageToEventChannel(event, describe(presets.list(userId)));
    }

    private static String describe(List<UserDeckPreset> presets) {
        if (presets.isEmpty()) {
            return "You have no deck presets yet. Save one from a game with `/special2 deck_preset`.";
        }
        StringBuilder sb = new StringBuilder("Your deck presets (")
                .append(presets.size())
                .append('/')
                .append(UserDeckPresetService.MAX_SLOTS)
                .append("):");
        for (UserDeckPreset preset : presets) {
            sb.append("\n- Slot ").append(preset.slot()).append(": ").append(preset.name());
        }
        return sb.toString();
    }
}
