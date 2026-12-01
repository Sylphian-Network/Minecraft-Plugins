package net.sylphian.minecraft.auction.command.player;

import dev.jorel.commandapi.arguments.Argument;
import dev.jorel.commandapi.arguments.LiteralArgument;
import dev.jorel.commandapi.arguments.StringArgument;
import dev.jorel.commandapi.executors.CommandArguments;
import net.sylphian.minecraft.auction.command.AuctionCommandContext;
import net.sylphian.minecraft.auction.command.SubCommand;
import net.sylphian.minecraft.auction.config.AuctionConfig;
import net.sylphian.minecraft.auction.service.AuctionResults.ListResult;
import net.sylphian.minecraft.economy.util.MoneyFormat;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.math.BigDecimal;
import java.math.RoundingMode;

import static net.sylphian.minecraft.auction.command.AuctionCommandContext.MINI;

/** {@code /ah sell <price> [hours]} — lists the held item for a fixed price. */
public final class SellSubCommand implements SubCommand {

    private final AuctionCommandContext ctx;

    public SellSubCommand(AuctionCommandContext ctx) {
        this.ctx = ctx;
    }

    @Override
    public Argument<?> branch() {
        return new LiteralArgument("sell")
                .executesPlayer((Player player, CommandArguments _) ->
                        player.sendMessage(MINI.deserialize("<red>Usage: /ah sell <price> [hours]")))
                .then(new StringArgument("price")
                        .executesPlayer((Player player, CommandArguments args) ->
                                handleSell(player, (String) args.get("price"), null))
                        .then(new StringArgument("hours")
                                .executesPlayer((Player player, CommandArguments args) ->
                                        handleSell(player, (String) args.get("price"), (String) args.get("hours")))));
    }

    private void handleSell(Player player, String rawPrice, String rawHours) {
        AuctionConfig cfg = ctx.service().config();

        BigDecimal price = MoneyFormat.parse(rawPrice);
        if (price == null || price.signum() <= 0) {
            player.sendMessage(MINI.deserialize("<red>'" + rawPrice + "' is not a valid price."));
            return;
        }
        price = price.setScale(2, RoundingMode.HALF_UP);
        if (price.compareTo(cfg.minPrice()) < 0 || price.compareTo(cfg.maxPrice()) > 0) {
            player.sendMessage(MINI.deserialize("<red>Price must be between <gold>" + MoneyFormat.format(cfg.minPrice())
                    + "</gold> and <gold>" + MoneyFormat.format(cfg.maxPrice()) + "</gold>."));
            return;
        }

        long durationSeconds;
        if (rawHours == null) {
            durationSeconds = cfg.defaultDuration();
        } else {
            Long resolved = resolveHours(cfg, rawHours);
            if (resolved == null) {
                player.sendMessage(MINI.deserialize("<red>Invalid duration. Allowed hours: <white>"
                        + cfg.allowedDurations().stream().map(s -> String.valueOf(s / 3600)).toList()));
                return;
            }
            durationSeconds = resolved;
        }

        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            player.sendMessage(MINI.deserialize("<red>Hold the item you want to sell."));
            return;
        }
        if (cfg.blacklistedMaterials().contains(hand.getType())) {
            player.sendMessage(MINI.deserialize("<red>That item can't be listed."));
            return;
        }

        BigDecimal finalPrice = price;
        ctx.service().createListing(player, finalPrice, durationSeconds).thenAccept(result ->
                        Bukkit.getScheduler().runTask(ctx.plugin(), () -> sendResult(player, result, finalPrice)))
                .exceptionally(ex -> {
                    Bukkit.getScheduler().runTask(ctx.plugin(), () ->
                            player.sendMessage(MINI.deserialize("<red>Something went wrong; check your collection box (<white>/ah collect</white>).")));
                    return null;
                });
    }

    private Long resolveHours(AuctionConfig cfg, String rawHours) {
        long hours;
        try {
            hours = Long.parseLong(rawHours.trim());
        } catch (NumberFormatException e) {
            return null;
        }
        if (hours <= 0) {
            return null;
        }
        return cfg.resolveDuration(hours * 3600L);
    }

    private void sendResult(Player player, ListResult result, BigDecimal price) {
        switch (result.outcome()) {
            case SUCCESS -> player.sendMessage(MINI.deserialize("<green>Listed <white>" + result.itemName()
                    + " <green>for <gold>" + MoneyFormat.format(price) + "</gold>. Fee: <gold>"
                    + MoneyFormat.format(result.fee()) + "</gold>."));
            case TOO_MANY -> player.sendMessage(MINI.deserialize("<red>You already have the maximum number of active listings."));
            case NO_ITEM -> player.sendMessage(MINI.deserialize("<red>You must be holding an item to sell."));
            case CANT_AFFORD_FEE -> player.sendMessage(MINI.deserialize("<red>You can't afford the listing fee."));
            case ERROR -> player.sendMessage(MINI.deserialize("<red>Something went wrong; check your collection box (<white>/ah collect</white>)."));
        }
    }
}
