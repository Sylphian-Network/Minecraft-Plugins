package net.sylphian.minecraft.auction.command.admin;

import dev.jorel.commandapi.arguments.Argument;
import dev.jorel.commandapi.arguments.LiteralArgument;
import dev.jorel.commandapi.executors.CommandArguments;
import net.sylphian.minecraft.auction.command.SubCommand;
import org.bukkit.command.CommandSender;

import java.util.function.Consumer;

/** {@code /ah admin reload} — reloads the auction config. */
public final class ReloadSubCommand implements SubCommand {

    private final Consumer<CommandSender> reloadAction;

    public ReloadSubCommand(Consumer<CommandSender> reloadAction) {
        this.reloadAction = reloadAction;
    }

    @Override
    public Argument<?> branch() {
        return new LiteralArgument("reload")
                .executes((CommandSender sender, CommandArguments _) -> reloadAction.accept(sender));
    }
}
