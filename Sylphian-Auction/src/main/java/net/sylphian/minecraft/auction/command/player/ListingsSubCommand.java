package net.sylphian.minecraft.auction.command.player;

import dev.jorel.commandapi.arguments.Argument;
import dev.jorel.commandapi.arguments.LiteralArgument;
import dev.jorel.commandapi.executors.CommandArguments;
import net.sylphian.minecraft.auction.command.AuctionCommandContext;
import net.sylphian.minecraft.auction.command.SubCommand;
import org.bukkit.entity.Player;

/** {@code /ah listings} — opens the player's own listings GUI. */
public final class ListingsSubCommand implements SubCommand {

    private final AuctionCommandContext ctx;

    public ListingsSubCommand(AuctionCommandContext ctx) {
        this.ctx = ctx;
    }

    @Override
    public Argument<?> branch() {
        return new LiteralArgument("listings")
                .executesPlayer((Player player, CommandArguments _) -> ctx.myListingsMenu().open(player));
    }
}
