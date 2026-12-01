package net.sylphian.minecraft.auction.gui;

import net.sylphian.minecraft.auction.db.models.AuctionListing;
import net.sylphian.minecraft.auction.model.BrowseSort;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** Holder for the browse GUI, carrying the current page, sort, and the listings shown on it. */
public class AuctionBrowseHolder implements InventoryHolder {

    private final AuctionBrowseMenu menu;
    private final int page;
    private final BrowseSort sort;
    private final List<AuctionListing> pageListings;

    public AuctionBrowseHolder(AuctionBrowseMenu menu, int page, BrowseSort sort, List<AuctionListing> pageListings) {
        this.menu = menu;
        this.page = page;
        this.sort = sort;
        this.pageListings = pageListings;
    }

    public AuctionBrowseMenu getMenu() {
        return menu;
    }

    public int getPage() {
        return page;
    }

    public BrowseSort getSort() {
        return sort;
    }

    public List<AuctionListing> getPageListings() {
        return pageListings;
    }

    @Override
    @SuppressWarnings("NullableProblems")
    public @Nullable Inventory getInventory() {
        return null;
    }
}
