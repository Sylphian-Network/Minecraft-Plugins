package net.sylphian.minecraft.auction.command.admin;

import dev.jorel.commandapi.arguments.Argument;
import dev.jorel.commandapi.arguments.EntitySelectorArgument;
import dev.jorel.commandapi.arguments.LiteralArgument;
import dev.jorel.commandapi.executors.CommandArguments;
import net.sylphian.minecraft.auction.command.AuctionCommandContext;
import net.sylphian.minecraft.auction.command.SubCommand;
import net.sylphian.minecraft.auction.db.models.AuctionListing;
import net.sylphian.minecraft.economy.util.MoneyFormat;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Objects;

import static net.sylphian.minecraft.auction.command.AuctionCommandContext.MINI;

/** {@code /ah admin listings <player>} — lists a player's live listings with their ids. */
public final class PlayerListingsSubCommand implements SubCommand {

    private final AuctionCommandContext ctx;

    public PlayerListingsSubCommand(AuctionCommandContext ctx) {
        this.ctx = ctx;
    }

    @Override
    public Argument<?> branch() {
        return new LiteralArgument("listings")
                .executes((CommandSender sender, CommandArguments _) ->
                        sender.sendMessage(MINI.deserialize("<red>Usage: /ah admin listings <player>")))
                .then(new EntitySelectorArgument.OnePlayer("player")
                        .executes((CommandSender sender, CommandArguments args) ->
                                handle(sender, (Player) Objects.requireNonNull(args.get("player")))));
    }

    private void handle(CommandSender sender, Player target) {
        ctx.listings().findBySeller(target.getUniqueId()).thenAccept(list ->
                Bukkit.getScheduler().runTask(ctx.plugin(), () -> print(sender, target, list)));
    }

    private void print(CommandSender sender, Player target, List<AuctionListing> list) {
        sender.sendMessage(MINI.deserialize("<yellow>" + target.getName() + "'s listings (<white>" + list.size() + "</white>):"));
        for (AuctionListing listing : list) {
            sender.sendMessage(MINI.deserialize("<gray>- <white>" + listing.itemDisplay()
                    + " <gray>x" + listing.quantity()
                    + " <gray>for <gold>" + MoneyFormat.format(listing.price())
                    + " <dark_gray>(" + listing.listingId() + ")"));
        }
    }
}
