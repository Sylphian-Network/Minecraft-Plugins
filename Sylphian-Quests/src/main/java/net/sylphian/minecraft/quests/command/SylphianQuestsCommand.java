package net.sylphian.minecraft.quests.command;

import dev.jorel.commandapi.CommandTree;
import dev.jorel.commandapi.executors.CommandArguments;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.sylphian.minecraft.quests.SylphianQuests;
import net.sylphian.minecraft.quests.command.admin.FlagSubCommand;
import net.sylphian.minecraft.quests.command.admin.ReloadSubCommand;
import net.sylphian.minecraft.quests.command.admin.ResetSubCommand;
import net.sylphian.minecraft.quests.command.admin.TreeSubCommand;
import net.sylphian.minecraft.quests.command.admin.ValidateSubCommand;
import net.sylphian.minecraft.quests.service.QuestService;
import org.bukkit.command.CommandSender;

import java.util.List;

/**
 * Builds and registers the operator-only {@code /sylphian-quests} command tree.
 * Requires {@code sylphian.quests.admin}.
 */
public final class SylphianQuestsCommand {

    private static final String PERMISSION = "sylphian.quests.admin";

    public static final MiniMessage MINI = MiniMessage.miniMessage();

    private final List<SubCommand> subCommands;

    public SylphianQuestsCommand(SylphianQuests plugin, QuestService service) {
        this.subCommands = List.of(
                new ReloadSubCommand(plugin),
                new ValidateSubCommand(plugin, service),
                new TreeSubCommand(plugin, service),
                new ResetSubCommand(service),
                new FlagSubCommand(service));
    }

    /** Builds the {@code /sylphian-quests} tree with every admin subcommand and registers it. */
    public void register() {
        CommandTree tree = new CommandTree("sylphian-quests")
                .withPermission(PERMISSION)
                .withShortDescription("Administrative quest commands.")
                .executes((CommandSender sender, CommandArguments ignored) -> sendUsage(sender));

        for (SubCommand sub : subCommands) {
            tree.then(sub.branch());
        }

        tree.register();
    }

    private void sendUsage(CommandSender sender) {
        sender.sendMessage(MINI.deserialize("""
                <yellow>--- /sylphian-quests commands ---
                <white>/sylphian-quests reload
                <white>/sylphian-quests validate [export] <gray>- content check; export writes validation-report.json
                <white>/sylphian-quests tree [questline] [export] <gray>- graph view; export writes questlines.dot + .json (Graphviz)
                <white>/sylphian-quests reset <player> <quest> <gray>- clears the quest and the flags it writes
                <white>/sylphian-quests flag <player> get|set|clear|list <gray>- inspect and edit story flags"""));
    }
}
