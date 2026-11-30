package net.sylphian.minecraft.auction.command.player;

import dev.jorel.commandapi.arguments.Argument;
import dev.jorel.commandapi.arguments.LiteralArgument;
import dev.jorel.commandapi.executors.CommandArguments;
import net.sylphian.minecraft.auction.command.AuctionCommandContext;
import net.sylphian.minecraft.auction.command.SubCommand;
import org.bukkit.entity.Player;

/** {@code /ah collect} — opens the player's collection box GUI. */
public final class CollectSubCommand implements SubCommand {

    private final AuctionCommandContext ctx;

    public CollectSubCommand(AuctionCommandContext ctx) {
        this.ctx = ctx;
    }

    @Override
    public Argument<?> branch() {
        return new LiteralArgument("collect")
                .executesPlayer((Player player, CommandArguments _) -> ctx.collectionMenu().open(player));
    }
}
