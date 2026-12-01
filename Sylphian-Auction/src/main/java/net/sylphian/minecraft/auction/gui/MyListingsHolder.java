package net.sylphian.minecraft.auction.gui;

import net.sylphian.minecraft.auction.db.models.AuctionListing;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** Holder for the "your listings" GUI, carrying the listings shown. */
public class MyListingsHolder implements InventoryHolder {

    private final MyListingsMenu menu;
    private final List<AuctionListing> listings;

    public MyListingsHolder(MyListingsMenu menu, List<AuctionListing> listings) {
        this.menu = menu;
        this.listings = listings;
    }

    public MyListingsMenu getMenu() {
        return menu;
    }

    public List<AuctionListing> getListings() {
        return listings;
    }

    @Override
    @SuppressWarnings("NullableProblems")
    public @Nullable Inventory getInventory() {
        return null;
    }
}
