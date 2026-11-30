package net.sylphian.minecraft.auction.gui;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.sylphian.minecraft.auction.db.models.AuctionListing;
import net.sylphian.minecraft.auction.db.models.MailboxEntry;
import net.sylphian.minecraft.auction.service.ItemCodec;
import net.sylphian.minecraft.economy.util.MoneyFormat;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/** Builds inventory icons for listings and mailbox entries, and formats durations. */
public final class AuctionDisplay {

    static final MiniMessage MINI = MiniMessage.miniMessage();

    private AuctionDisplay() {
    }

    /** Builds a browse-menu icon for a listing: the real item with price/seller/time-left lore. */
    public static ItemStack listingIcon(AuctionListing listing, long now) {
        ItemStack icon = ItemCodec.deserialize(listing.itemData()).orElseGet(() -> new ItemStack(Material.BARRIER)).clone();
        appendLore(icon, List.of(
                "<gray>Price: <gold>" + MoneyFormat.format(listing.price()),
                "<gray>Seller: <white>" + listing.sellerName(),
                "<gray>Time left: <white>" + formatDuration(listing.expiresAt() - now),
                "",
                "<green>Click to buy"));
        return icon;
    }

    /** Builds a my-listings icon: the real item with price/time-left lore and a cancel hint. */
    public static ItemStack ownListingIcon(AuctionListing listing, long now) {
        ItemStack icon = ItemCodec.deserialize(listing.itemData()).orElseGet(() -> new ItemStack(Material.BARRIER)).clone();
        appendLore(icon, List.of(
                "<gray>Price: <gold>" + MoneyFormat.format(listing.price()),
                "<gray>Time left: <white>" + formatDuration(listing.expiresAt() - now),
                "",
                "<red>Click to cancel and reclaim"));
        return icon;
    }

    /** Builds a collection-box icon: the real item with a reason line and a collect hint. */
    public static ItemStack mailIcon(MailboxEntry entry) {
        ItemStack icon = ItemCodec.deserialize(entry.itemData()).orElseGet(() -> new ItemStack(Material.BARRIER)).clone();
        appendLore(icon, List.of(
                "<gray>Reason: <white>" + reasonLabel(entry),
                "",
                "<green>Click to collect"));
        return icon;
    }

    /** Formats a remaining duration in seconds as up to two units (e.g. "2d 3h", "5m"). */
    public static String formatDuration(long seconds) {
        if (seconds <= 0) {
            return "expired";
        }
        long days = seconds / 86400;
        long hours = (seconds % 86400) / 3600;
        long minutes = (seconds % 3600) / 60;
        if (days > 0) {
            return days + "d " + hours + "h";
        }
        if (hours > 0) {
            return hours + "h " + minutes + "m";
        }
        if (minutes > 0) {
            return minutes + "m";
        }
        return "<1m";
    }

    private static String reasonLabel(MailboxEntry entry) {
        return switch (entry.reason()) {
            case PURCHASED -> "Purchased";
            case RETURNED -> "Returned";
            case EXPIRED -> "Expired listing";
        };
    }

    private static void appendLore(ItemStack icon, List<String> extraLines) {
        ItemMeta meta = icon.getItemMeta();
        List<Component> lore = meta.hasLore() ? new ArrayList<>(meta.lore()) : new ArrayList<>();
        if (!lore.isEmpty()) {
            lore.add(Component.empty());
        }
        for (String line : extraLines) {
            lore.add(MINI.deserialize(line).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE));
        }
        meta.lore(lore);
        icon.setItemMeta(meta);
    }
}
