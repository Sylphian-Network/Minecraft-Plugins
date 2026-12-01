package net.sylphian.minecraft.auction.command.admin;

import dev.jorel.commandapi.arguments.Argument;
import dev.jorel.commandapi.arguments.LiteralArgument;
import dev.jorel.commandapi.arguments.StringArgument;
import dev.jorel.commandapi.executors.CommandArguments;
import net.sylphian.minecraft.auction.command.AuctionCommandContext;
import net.sylphian.minecraft.auction.command.SubCommand;
import net.sylphian.minecraft.auction.service.AuctionResults.CancelOutcome;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;

import java.util.UUID;

import static net.sylphian.minecraft.auction.command.AuctionCommandContext.MINI;

/** {@code /ah admin remove <listingId>} — force-cancels a listing, returning the item to the seller. */
public final class RemoveSubCommand implements SubCommand {

    private final AuctionCommandContext ctx;

    public RemoveSubCommand(AuctionCommandContext ctx) {
        this.ctx = ctx;
    }

    @Override
    public Argument<?> branch() {
        return new LiteralArgument("remove")
                .executes((CommandSender sender, CommandArguments _) ->
                        sender.sendMessage(MINI.deserialize("<red>Usage: /ah admin remove <listingId>")))
                .then(new StringArgument("id")
                        .executes((CommandSender sender, CommandArguments args) -> handleRemove(sender, (String) args.get("id"))));
    }

    private void handleRemove(CommandSender sender, String rawId) {
        UUID id;
        try {
            id = UUID.fromString(rawId);
        } catch (IllegalArgumentException e) {
            sender.sendMessage(MINI.deserialize("<red>'" + rawId + "' is not a valid listing id."));
            return;
        }

        ctx.service().adminRemove(id).thenAccept(outcome ->
                Bukkit.getScheduler().runTask(ctx.plugin(), () -> sendResult(sender, outcome)));
    }

    private void sendResult(CommandSender sender, CancelOutcome outcome) {
        switch (outcome) {
            case SUCCESS -> sender.sendMessage(MINI.deserialize("<green>Listing removed; the item was returned to the seller."));
            case NOT_FOUND -> sender.sendMessage(MINI.deserialize("<red>No such listing."));
            case NOT_CANCELLABLE -> sender.sendMessage(MINI.deserialize("<red>That listing can't be removed (it may have sold or expired)."));
            case NOT_OWNER -> sender.sendMessage(MINI.deserialize("<red>That listing can't be removed."));
        }
    }
}
