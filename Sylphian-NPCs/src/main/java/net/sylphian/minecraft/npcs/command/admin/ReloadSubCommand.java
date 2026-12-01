package net.sylphian.minecraft.npcs.command.admin;

import dev.jorel.commandapi.arguments.Argument;
import dev.jorel.commandapi.arguments.LiteralArgument;
import dev.jorel.commandapi.executors.CommandArguments;
import net.sylphian.minecraft.npcs.SylphianNPCs;
import net.sylphian.minecraft.npcs.command.SubCommand;
import org.bukkit.command.CommandSender;

/** {@code /sylphian-npcs reload}: rebuilds NPCs, placements, and dialogues from disk. */
public final class ReloadSubCommand implements SubCommand {

    private final SylphianNPCs plugin;

    public ReloadSubCommand(SylphianNPCs plugin) {
        this.plugin = plugin;
    }

    @Override
    public Argument<?> branch() {
        return new LiteralArgument("reload")
                .executes((CommandSender sender, CommandArguments _) -> plugin.reload(sender));
    }
}
