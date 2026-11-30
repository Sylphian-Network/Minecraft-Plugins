package net.sylphian.minecraft.auction.gui;

import net.kyori.adventure.text.Component;
import net.sylphian.minecraft.auction.db.models.AuctionListing;
import net.sylphian.minecraft.auction.model.BrowseSort;
import net.sylphian.minecraft.auction.service.AuctionService;
import net.sylphian.minecraft.auction.service.ItemCodec;
import net.sylphian.minecraft.economy.util.MoneyFormat;
import net.sylphian.minecraft.items.util.ItemBuilder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Instant;

import static net.sylphian.minecraft.auction.gui.AuctionDisplay.MINI;

/** A small confirmation GUI shown before money is spent on a purchase. */
public class AuctionConfirmMenu {

    private static final int SLOT_CONFIRM = 11;
    private static final int SLOT_PREVIEW = 13;
    private static final int SLOT_CANCEL = 15;

    private final JavaPlugin plugin;
    private final AuctionService service;
    private final AuctionBrowseMenu browseMenu;

    public AuctionConfirmMenu(JavaPlugin plugin, AuctionService service, AuctionBrowseMenu browseMenu) {
        this.plugin = plugin;
        this.service = service;
        this.browseMenu = browseMenu;
    }

    /** Opens the confirmation GUI for a listing. */
    public void open(Player player, AuctionListing listing, int page, BrowseSort sort) {
        long now = Instant.now().getEpochSecond();
        AuctionConfirmHolder holder = new AuctionConfirmHolder(this, listing, page, sort);
        Inventory inventory = Bukkit.createInventory(holder, 27, MINI.deserialize("<dark_aqua>Confirm Purchase"));

        ItemStack filler = new ItemBuilder(Material.GRAY_STAINED_GLASS_PANE).name(Component.empty()).build();
        for (int i = 0; i < 27; i++) {
            inventory.setItem(i, filler);
        }

        inventory.setItem(SLOT_PREVIEW, ItemCodec.deserialize(listing.itemData()).orElseGet(() -> new ItemStack(Material.BARRIER)));
        inventory.setItem(SLOT_CONFIRM, new ItemBuilder(Material.LIME_WOOL)
                .name("<green>Confirm Purchase")
                .lore("<gray>Price: <gold>" + MoneyFormat.format(listing.price()),
                        "<gray>Seller: <white>" + listing.sellerName(),
                        "<gray>Time left: <white>" + AuctionDisplay.formatDuration(listing.expiresAt() - now))
                .build());
        inventory.setItem(SLOT_CANCEL, new ItemBuilder(Material.RED_WOOL).name("<red>Cancel").build());

        player.openInventory(inventory);
    }

    /** Handles a click within the confirmation GUI. */
    public void handleClick(Player player, AuctionConfirmHolder holder, int slot) {
        if (slot == SLOT_CANCEL) {
            browseMenu.open(player, holder.getPage(), holder.getSort());
            return;
        }
        if (slot != SLOT_CONFIRM) {
            return;
        }

        AuctionListing listing = holder.getListing();
        int page = holder.getPage();
        BrowseSort sort = holder.getSort();
        service.buy(player.getUniqueId(), listing.listingId()).thenAccept(result ->
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            sendResult(player, result, listing);
                            browseMenu.open(player, page, sort);
                        }))
                .exceptionally(ex -> {
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        player.sendMessage(MINI.deserialize("<red>Something went wrong. Please try again."));
                        browseMenu.open(player, page, sort);
                    });
                    return null;
                });
    }

    private void sendResult(Player player, net.sylphian.minecraft.auction.service.AuctionResults.BuyResult result, AuctionListing listing) {
        switch (result.outcome()) {
            case SUCCESS -> player.sendMessage(MINI.deserialize("<green>Purchased <white>" + listing.itemDisplay()
                    + " <green>for <gold>" + MoneyFormat.format(listing.price())
                    + "</gold>. Collect it with <white>/ah collect</white>."));
            case NOT_AVAILABLE -> player.sendMessage(MINI.deserialize("<red>That listing is no longer available."));
            case CANNOT_BUY_OWN -> player.sendMessage(MINI.deserialize("<red>You can't buy your own listing."));
            case INSUFFICIENT_FUNDS -> player.sendMessage(MINI.deserialize("<red>You don't have enough money for that."));
        }
    }
}
