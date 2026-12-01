package net.sylphian.minecraft.auction.gui;

import net.kyori.adventure.text.Component;
import net.sylphian.minecraft.auction.db.api.IAuctionListingRepository;
import net.sylphian.minecraft.auction.db.models.AuctionListing;
import net.sylphian.minecraft.auction.service.AuctionResults.CancelOutcome;
import net.sylphian.minecraft.auction.service.AuctionService;
import net.sylphian.minecraft.items.util.ItemBuilder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Instant;
import java.util.List;

import static net.sylphian.minecraft.auction.gui.AuctionDisplay.MINI;

/** GUI showing a player's own live listings, with click-to-cancel. */
public class MyListingsMenu {

    private static final int CAPACITY = 45;

    private final JavaPlugin plugin;
    private final IAuctionListingRepository listings;
    private final AuctionService service;

    public MyListingsMenu(JavaPlugin plugin, IAuctionListingRepository listings, AuctionService service) {
        this.plugin = plugin;
        this.listings = listings;
        this.service = service;
    }

    /** Opens the GUI, fetching the player's listings asynchronously. */
    public void open(Player player) {
        listings.findBySeller(player.getUniqueId()).thenAccept(list ->
                Bukkit.getScheduler().runTask(plugin, () -> build(player, list)));
    }

    private void build(Player player, List<AuctionListing> list) {
        long now = Instant.now().getEpochSecond();
        MyListingsHolder holder = new MyListingsHolder(this, list);
        Inventory inventory = Bukkit.createInventory(holder, 54, MINI.deserialize("<dark_aqua>Your Listings"));

        int shown = Math.min(list.size(), CAPACITY);
        for (int i = 0; i < shown; i++) {
            inventory.setItem(i, AuctionDisplay.ownListingIcon(list.get(i), now));
        }

        ItemStack filler = new ItemBuilder(Material.BLACK_STAINED_GLASS_PANE).name(Component.empty()).build();
        for (int i = CAPACITY; i < 54; i++) {
            inventory.setItem(i, filler);
        }
        inventory.setItem(49, new ItemBuilder(Material.BOOK).name("<aqua>Your Listings")
                .lore("<gray>Active: <white>" + list.size()).build());
        inventory.setItem(53, new ItemBuilder(Material.BARRIER).name("<red>Close").build());

        player.openInventory(inventory);
    }

    /** Handles a click within the my-listings GUI. */
    public void handleClick(Player player, MyListingsHolder holder, int slot) {
        if (slot == 53) {
            player.closeInventory();
            return;
        }
        List<AuctionListing> list = holder.getListings();
        if (slot < 0 || slot >= CAPACITY || slot >= list.size()) {
            return;
        }
        AuctionListing listing = list.get(slot);
        service.cancelListing(listing.listingId(), player.getUniqueId()).thenAccept(outcome ->
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            sendResult(player, outcome);
                            open(player);
                        }))
                .exceptionally(ex -> {
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        player.sendMessage(MINI.deserialize("<red>Something went wrong. Please try again."));
                        open(player);
                    });
                    return null;
                });
    }

    private void sendResult(Player player, CancelOutcome outcome) {
        switch (outcome) {
            case SUCCESS -> player.sendMessage(MINI.deserialize("<green>Listing cancelled. The item is in your collection box (<white>/ah collect</white>)."));
            case NOT_FOUND -> player.sendMessage(MINI.deserialize("<red>That listing no longer exists."));
            case NOT_OWNER -> player.sendMessage(MINI.deserialize("<red>That isn't your listing."));
            case NOT_CANCELLABLE -> player.sendMessage(MINI.deserialize("<red>That listing can't be cancelled right now."));
        }
    }
}
