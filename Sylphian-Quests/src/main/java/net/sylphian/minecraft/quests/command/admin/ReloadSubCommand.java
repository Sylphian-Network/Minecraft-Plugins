package net.sylphian.minecraft.quests.command.admin;

import dev.jorel.commandapi.arguments.Argument;
import dev.jorel.commandapi.arguments.LiteralArgument;
import dev.jorel.commandapi.executors.CommandArguments;
import net.sylphian.minecraft.quests.SylphianQuests;
import net.sylphian.minecraft.quests.command.SubCommand;
import org.bukkit.command.CommandSender;

/** {@code /sylphian-quests reload}: rebuilds quests from disk. */
public final class ReloadSubCommand implements SubCommand {

    private final SylphianQuests plugin;

    public ReloadSubCommand(SylphianQuests plugin) {
        this.plugin = plugin;
    }

    @Override
    public Argument<?> branch() {
        return new LiteralArgument("reload")
                .executes((CommandSender sender, CommandArguments ignored) -> plugin.reload(sender));
    }
}
