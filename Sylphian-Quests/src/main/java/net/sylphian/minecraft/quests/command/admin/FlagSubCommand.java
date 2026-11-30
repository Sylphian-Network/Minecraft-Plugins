package net.sylphian.minecraft.quests.command.admin;

import dev.jorel.commandapi.arguments.Argument;
import dev.jorel.commandapi.arguments.ArgumentSuggestions;
import dev.jorel.commandapi.arguments.EntitySelectorArgument;
import dev.jorel.commandapi.arguments.GreedyStringArgument;
import dev.jorel.commandapi.arguments.LiteralArgument;
import dev.jorel.commandapi.arguments.StringArgument;
import dev.jorel.commandapi.executors.CommandArguments;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.sylphian.minecraft.quests.command.SubCommand;
import net.sylphian.minecraft.quests.config.FlagDefinition;
import net.sylphian.minecraft.quests.service.QuestService;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Map;

/**
 * {@code /sylphian-quests flag <player> get|set|clear|list}: inspects and edits a player's story
 * flags, for testing choice branches and unsticking a bad flag state.
 *
 * <p>Keys and values suggest from the declared registry and are checked against it, so a typo is
 * refused rather than written. An undeclared key can still be forced with {@code --force} for
 * deliberate off-registry testing.</p>
 */
public final class FlagSubCommand implements SubCommand {

    private static final MiniMessage MINI = MiniMessage.miniMessage();
    private static final String FORCE = "--force";

    private final QuestService service;

    public FlagSubCommand(QuestService service) {
        this.service = service;
    }

    @Override
    public Argument<?> branch() {
        return new LiteralArgument("flag")
                .then(new EntitySelectorArgument.OnePlayer("player")
                        .then(new LiteralArgument("get").then(keyArgument()
                                .executes((CommandSender sender, CommandArguments args) -> get(sender, args))))
                        .then(new LiteralArgument("clear").then(keyArgument()
                                .executes((CommandSender sender, CommandArguments args) -> clear(sender, args))))
                        .then(new LiteralArgument("list")
                                .executes((CommandSender sender, CommandArguments args) -> list(sender, args)))
                        .then(new LiteralArgument("set").then(keyArgument()
                                .then(new GreedyStringArgument("value")
                                        .replaceSuggestions(ArgumentSuggestions.strings(info -> valuesFor(
                                                info.previousArgs().getRaw("key"))))
                                        .executes((CommandSender sender, CommandArguments args) ->
                                                set(sender, args))))));
    }

    private Argument<String> keyArgument() {
        return new StringArgument("key").replaceSuggestions(ArgumentSuggestions.strings(info ->
                service.config().flags().keySet().toArray(new String[0])));
    }

    private String[] valuesFor(String key) {
        FlagDefinition declared = key == null ? null : service.config().flags().get(key);
        if (declared == null) return new String[0];
        return switch (declared.type()) {
            case CHOICE -> declared.values().toArray(new String[0]);
            case BOOLEAN -> new String[]{"true", "false"};
            case NUMBER -> new String[]{"0", "1"};
        };
    }

    private void get(CommandSender sender, CommandArguments args) {
        Player target = (Player) args.get("player");
        String key = (String) args.get("key");
        String value = service.flag(target, key);
        sender.sendMessage(value == null
                ? MINI.deserialize("<gray>" + target.getName() + " has no flag '" + key + "' set.")
                : MINI.deserialize("<white>" + key + " <dark_gray>= <yellow>" + value));
    }

    private void list(CommandSender sender, CommandArguments args) {
        Player target = (Player) args.get("player");
        Map<String, String> flags = service.flags(target);
        if (flags.isEmpty()) {
            sender.sendMessage(MINI.deserialize("<gray>" + target.getName() + " has no flags set."));
            return;
        }
        sender.sendMessage(MINI.deserialize("<yellow>Flags for " + target.getName() + ":"));
        flags.forEach((key, value) ->
                sender.sendMessage(MINI.deserialize("<white>  " + key + " <dark_gray>= <yellow>" + value)));
    }

    private void set(CommandSender sender, CommandArguments args) {
        Player target = (Player) args.get("player");
        String key = (String) args.get("key");
        String raw = (String) args.get("value");
        boolean force = raw != null && raw.endsWith(FORCE);
        String value = force ? raw.substring(0, raw.length() - FORCE.length()).trim() : raw;

        if (value == null || value.isEmpty()) {
            sender.sendMessage(MINI.deserialize("<red>A value is required. Use 'clear' to remove a flag."));
            return;
        }
        if (!force && refuse(sender, key, value)) return;

        service.setFlag(target, key, value);
        sender.sendMessage(MINI.deserialize("<green>Set <white>" + key + "<green> to <white>" + value
                + "<green> for " + target.getName() + "."));
    }

    private void clear(CommandSender sender, CommandArguments args) {
        Player target = (Player) args.get("player");
        String key = (String) args.get("key");
        service.clearFlag(target, key);
        sender.sendMessage(MINI.deserialize("<green>Cleared <white>" + key + "<green> for " + target.getName() + "."));
    }

    /** @return true if the write was refused, having told the sender why */
    private boolean refuse(CommandSender sender, String key, String value) {
        FlagDefinition declared = service.config().flags().get(key);
        if (declared == null) {
            sender.sendMessage(MINI.deserialize("<red>No flag '" + key
                    + "' is declared. Add it to a 'flags:' block, or append <white>" + FORCE
                    + "<red> to set it anyway."));
            return true;
        }
        String bad = declared.rejectValue(value);
        if (bad != null) {
            sender.sendMessage(MINI.deserialize("<red>Flag '" + key + "' cannot hold that value: " + bad
                    + ". Append <white>" + FORCE + "<red> to set it anyway."));
            return true;
        }
        return false;
    }
}
