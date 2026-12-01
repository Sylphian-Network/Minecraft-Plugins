package net.sylphian.minecraft.quests.command.admin;

import dev.jorel.commandapi.arguments.Argument;
import dev.jorel.commandapi.arguments.ArgumentSuggestions;
import dev.jorel.commandapi.arguments.LiteralArgument;
import dev.jorel.commandapi.arguments.StringArgument;
import dev.jorel.commandapi.executors.CommandArguments;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.sylphian.minecraft.quests.SylphianQuests;
import net.sylphian.minecraft.quests.command.SubCommand;
import net.sylphian.minecraft.quests.service.QuestService;
import net.sylphian.minecraft.quests.service.QuestlineExporter;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * {@code /sylphian-quests tree [questline] [export]}: shows the questline graph. A
 * player sees an in-game dialog with per-step completion state; any sender sees a
 * plain-text tree. {@code export} writes DOT and JSON for external visualizers.
 */
public final class TreeSubCommand implements SubCommand {

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private final SylphianQuests plugin;
    private final QuestService service;

    public TreeSubCommand(SylphianQuests plugin, QuestService service) {
        this.plugin = plugin;
        this.service = service;
    }

    @Override
    public Argument<?> branch() {
        return new LiteralArgument("tree")
                .executes((CommandSender sender, CommandArguments ignored) -> show(sender, null, false))
                .then(new LiteralArgument("export")
                        .executes((CommandSender sender, CommandArguments ignored) -> show(sender, null, true)))
                .then(new StringArgument("questline")
                        .replaceSuggestions(ArgumentSuggestions.strings(info ->
                                service.config().questlines().keySet().toArray(new String[0])))
                        .executes((CommandSender sender, CommandArguments args) ->
                                show(sender, (String) args.get("questline"), false))
                        .then(new LiteralArgument("export")
                                .executes((CommandSender sender, CommandArguments args) ->
                                        show(sender, (String) args.get("questline"), true))));
    }

    private void show(CommandSender sender, @Nullable String questlineId, boolean export) {
        if (sender instanceof Player player) {
            service.openTree(player, questlineId);
        } else {
            for (String line : service.treeText(questlineId)) {
                sender.sendMessage(Component.text(line));
            }
        }
        if (export) {
            List<String> files = QuestlineExporter.writeExports(plugin.getDataFolder(), service.config(), plugin.getLogger());
            if (!files.isEmpty()) {
                sender.sendMessage(MINI.deserialize("<gray>Wrote <white>" + String.join(", ", files)));
            }
        }
    }
}
