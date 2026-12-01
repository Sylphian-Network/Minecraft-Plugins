package net.sylphian.minecraft.auction.listener;

import net.sylphian.minecraft.auction.gui.AuctionBrowseHolder;
import net.sylphian.minecraft.auction.gui.AuctionConfirmHolder;
import net.sylphian.minecraft.auction.gui.CollectionHolder;
import net.sylphian.minecraft.auction.gui.MyListingsHolder;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.InventoryHolder;

/** Routes clicks for every auction GUI to its menu and locks the icons against being moved. */
public class AuctionMenuListener implements Listener {

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        InventoryHolder holder = event.getInventory().getHolder();
        if (!isAuctionHolder(holder)) {
            return;
        }
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getClickedInventory() == null || !event.getClickedInventory().equals(event.getView().getTopInventory())) {
            return;
        }

        int slot = event.getRawSlot();
        switch (holder) {
            case AuctionBrowseHolder browse -> browse.getMenu().handleClick(player, browse, slot);
            case AuctionConfirmHolder confirm -> confirm.getMenu().handleClick(player, confirm, slot);
            case MyListingsHolder listings -> listings.getMenu().handleClick(player, listings, slot);
            case CollectionHolder collection -> collection.getMenu().handleClick(player, collection, slot);
            default -> {
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (isAuctionHolder(event.getInventory().getHolder())) {
            event.setCancelled(true);
        }
    }

    private boolean isAuctionHolder(InventoryHolder holder) {
        return holder instanceof AuctionBrowseHolder
                || holder instanceof AuctionConfirmHolder
                || holder instanceof MyListingsHolder
                || holder instanceof CollectionHolder;
    }
}
