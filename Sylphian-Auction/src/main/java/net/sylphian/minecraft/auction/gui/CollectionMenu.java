package net.sylphian.minecraft.auction.gui;

import net.kyori.adventure.text.Component;
import net.sylphian.minecraft.auction.db.api.IAuctionMailboxRepository;
import net.sylphian.minecraft.auction.db.models.MailboxEntry;
import net.sylphian.minecraft.auction.service.AuctionResults.CollectOutcome;
import net.sylphian.minecraft.auction.service.AuctionService;
import net.sylphian.minecraft.items.util.ItemBuilder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

import static net.sylphian.minecraft.auction.gui.AuctionDisplay.MINI;

/** GUI showing a player's pending deliveries, with click-to-collect. */
public class CollectionMenu {

    private static final int CAPACITY = 45;

    private final JavaPlugin plugin;
    private final IAuctionMailboxRepository mailbox;
    private final AuctionService service;

    public CollectionMenu(JavaPlugin plugin, IAuctionMailboxRepository mailbox, AuctionService service) {
        this.plugin = plugin;
        this.mailbox = mailbox;
        this.service = service;
    }

    /** Opens the GUI, fetching the player's mailbox asynchronously. */
    public void open(Player player) {
        mailbox.findByOwner(player.getUniqueId()).thenAccept(entries ->
                Bukkit.getScheduler().runTask(plugin, () -> build(player, entries)));
    }

    private void build(Player player, List<MailboxEntry> entries) {
        CollectionHolder holder = new CollectionHolder(this, entries);
        Inventory inventory = Bukkit.createInventory(holder, 54, MINI.deserialize("<dark_aqua>Collection Box"));

        int shown = Math.min(entries.size(), CAPACITY);
        for (int i = 0; i < shown; i++) {
            inventory.setItem(i, AuctionDisplay.mailIcon(entries.get(i)));
        }

        ItemStack filler = new ItemBuilder(Material.BLACK_STAINED_GLASS_PANE).name(Component.empty()).build();
        for (int i = CAPACITY; i < 54; i++) {
            inventory.setItem(i, filler);
        }
        inventory.setItem(49, new ItemBuilder(Material.CHEST).name("<aqua>Collection Box")
                .lore("<gray>Waiting: <white>" + entries.size()).build());
        inventory.setItem(53, new ItemBuilder(Material.BARRIER).name("<red>Close").build());

        player.openInventory(inventory);
    }

    /** Handles a click within the collection GUI. */
    public void handleClick(Player player, CollectionHolder holder, int slot) {
        if (slot == 53) {
            player.closeInventory();
            return;
        }
        List<MailboxEntry> entries = holder.getEntries();
        if (slot < 0 || slot >= CAPACITY || slot >= entries.size()) {
            return;
        }
        MailboxEntry entry = entries.get(slot);
        service.collect(player, entry.mailId()).thenAccept(outcome ->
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

    private void sendResult(Player player, CollectOutcome outcome) {
        switch (outcome) {
            case SUCCESS -> player.sendMessage(MINI.deserialize("<green>Item collected."));
            case NOT_FOUND -> player.sendMessage(MINI.deserialize("<red>That item is no longer there."));
            case INVENTORY_FULL -> player.sendMessage(MINI.deserialize("<red>Your inventory is full; make space and try again."));
            case CORRUPT -> player.sendMessage(MINI.deserialize("<red>That item could not be restored and was removed."));
        }
    }
}
