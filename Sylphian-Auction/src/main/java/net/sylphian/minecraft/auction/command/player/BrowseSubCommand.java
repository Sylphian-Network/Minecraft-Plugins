package net.sylphian.minecraft.auction.command.player;

import dev.jorel.commandapi.arguments.Argument;
import dev.jorel.commandapi.arguments.LiteralArgument;
import dev.jorel.commandapi.executors.CommandArguments;
import net.sylphian.minecraft.auction.command.AuctionCommandContext;
import net.sylphian.minecraft.auction.command.SubCommand;
import net.sylphian.minecraft.auction.model.BrowseSort;
import org.bukkit.entity.Player;

/** {@code /ah browse} — opens the auction browse GUI. */
public final class BrowseSubCommand implements SubCommand {

    private final AuctionCommandContext ctx;

    public BrowseSubCommand(AuctionCommandContext ctx) {
        this.ctx = ctx;
    }

    @Override
    public Argument<?> branch() {
        return new LiteralArgument("browse")
                .executesPlayer((Player player, CommandArguments _) ->
                        ctx.browseMenu().open(player, 0, BrowseSort.NEWEST));
    }
}
