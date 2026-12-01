package net.sylphian.minecraft.auction.gui;

import net.sylphian.minecraft.auction.db.models.AuctionListing;
import net.sylphian.minecraft.auction.model.BrowseSort;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jspecify.annotations.Nullable;

/** Holder for the purchase-confirmation GUI, carrying the target listing and the browse page to return to. */
public class AuctionConfirmHolder implements InventoryHolder {

    private final AuctionConfirmMenu menu;
    private final AuctionListing listing;
    private final int page;
    private final BrowseSort sort;

    public AuctionConfirmHolder(AuctionConfirmMenu menu, AuctionListing listing, int page, BrowseSort sort) {
        this.menu = menu;
        this.listing = listing;
        this.page = page;
        this.sort = sort;
    }

    public AuctionConfirmMenu getMenu() {
        return menu;
    }

    public AuctionListing getListing() {
        return listing;
    }

    public int getPage() {
        return page;
    }

    public BrowseSort getSort() {
        return sort;
    }

    @Override
    @SuppressWarnings("NullableProblems")
    public @Nullable Inventory getInventory() {
        return null;
    }
}
