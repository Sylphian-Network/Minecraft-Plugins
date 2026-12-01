package net.sylphian.minecraft.npcs.command;

import dev.jorel.commandapi.CommandTree;
import dev.jorel.commandapi.executors.CommandArguments;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.sylphian.minecraft.npcs.SylphianNPCs;
import net.sylphian.minecraft.npcs.command.admin.ReloadSubCommand;
import net.sylphian.minecraft.npcs.command.admin.ScheduleSubCommand;
import net.sylphian.minecraft.npcs.command.admin.ValidateSubCommand;
import org.bukkit.command.CommandSender;

import java.util.List;

/**
 * Builds and registers the operator-only {@code /sylphian-npcs} command tree.
 * Requires {@code sylphian.npcs.admin}.
 */
public final class SylphianNpcsCommand {

    private static final String PERMISSION = "sylphian.npcs.admin";

    public static final MiniMessage MINI = MiniMessage.miniMessage();

    private final List<SubCommand> subCommands;

    public SylphianNpcsCommand(SylphianNPCs plugin) {
        this.subCommands = List.of(
                new ReloadSubCommand(plugin),
                new ValidateSubCommand(plugin),
                new ScheduleSubCommand(plugin));
    }

    /** Builds the {@code /sylphian-npcs} tree with every admin subcommand and registers it. */
    public void register() {
        CommandTree tree = new CommandTree("sylphian-npcs")
                .withPermission(PERMISSION)
                .withShortDescription("Administrative NPC commands.")
                .executes((CommandSender sender, CommandArguments _) -> sendUsage(sender));

        for (SubCommand sub : subCommands) {
            tree.then(sub.branch());
        }

        tree.register();
    }

    private void sendUsage(CommandSender sender) {
        sender.sendMessage(MINI.deserialize("""
                <yellow>--- /sylphian-npcs commands ---
                <white>/sylphian-npcs reload
                <white>/sylphian-npcs validate [export]
                <white>/sylphian-npcs schedule [npc] [at HH:MM]"""));
    }
}
