package net.sylphian.minecraft.auction.gui;

import net.kyori.adventure.text.Component;
import net.sylphian.minecraft.auction.db.api.IAuctionListingRepository;
import net.sylphian.minecraft.auction.db.models.AuctionListing;
import net.sylphian.minecraft.auction.model.BrowseSort;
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

/** Paginated GUI listing all buyable auctions. */
public class AuctionBrowseMenu {

    private static final int PAGE_SIZE = 45;

    private final JavaPlugin plugin;
    private final IAuctionListingRepository listings;
    private AuctionConfirmMenu confirmMenu;

    public AuctionBrowseMenu(JavaPlugin plugin, IAuctionListingRepository listings) {
        this.plugin = plugin;
        this.listings = listings;
    }

    /** Wires the confirm menu opened when a listing is clicked. */
    public void setConfirmMenu(AuctionConfirmMenu confirmMenu) {
        this.confirmMenu = confirmMenu;
    }

    /** Opens the browse GUI at a page and sort, fetching the page asynchronously. */
    public void open(Player player, int page, BrowseSort sort) {
        listings.countActive().thenAccept(total -> {
            int maxPage = maxPage(total);
            int clamped = Math.clamp(page, 0, maxPage);
            listings.findActive(sort, PAGE_SIZE, clamped * PAGE_SIZE).thenAccept(pageListings ->
                    Bukkit.getScheduler().runTask(plugin, () ->
                            build(player, clamped, maxPage, sort, pageListings, total)));
        });
    }

    private void build(Player player, int page, int maxPage, BrowseSort sort, List<AuctionListing> pageListings, int total) {
        long now = Instant.now().getEpochSecond();
        AuctionBrowseHolder holder = new AuctionBrowseHolder(this, page, sort, pageListings);
        Inventory inventory = Bukkit.createInventory(holder, 54, MINI.deserialize("<dark_aqua>Auction House"));

        for (int i = 0; i < pageListings.size(); i++) {
            inventory.setItem(i, AuctionDisplay.listingIcon(pageListings.get(i), now));
        }

        fillBottomRow(inventory);
        inventory.setItem(45, sortIcon(sort));
        inventory.setItem(48, navIcon(Material.ARROW, "<yellow>Previous Page", page > 0));
        inventory.setItem(49, infoIcon(total, page, maxPage));
        inventory.setItem(50, navIcon(Material.ARROW, "<yellow>Next Page", page < maxPage));
        inventory.setItem(53, new ItemBuilder(Material.BARRIER).name("<red>Close").build());

        player.openInventory(inventory);
    }

    /** Handles a click within the browse GUI. */
    public void handleClick(Player player, AuctionBrowseHolder holder, int slot) {
        int page = holder.getPage();
        BrowseSort sort = holder.getSort();

        if (slot >= 0 && slot < PAGE_SIZE) {
            List<AuctionListing> pageListings = holder.getPageListings();
            if (slot < pageListings.size() && confirmMenu != null) {
                confirmMenu.open(player, pageListings.get(slot), page, sort);
            }
            return;
        }

        switch (slot) {
            case 45 -> open(player, 0, sort.next());
            case 48 -> {
                if (page > 0) open(player, page - 1, sort);
            }
            case 50 -> open(player, page + 1, sort);
            case 53 -> player.closeInventory();
            default -> {
            }
        }
    }

    private void fillBottomRow(Inventory inventory) {
        ItemStack filler = new ItemBuilder(Material.BLACK_STAINED_GLASS_PANE).name(Component.empty()).build();
        for (int i = PAGE_SIZE; i < 54; i++) {
            inventory.setItem(i, filler);
        }
    }

    private ItemStack sortIcon(BrowseSort sort) {
        String label = switch (sort) {
            case NEWEST -> "Newest first";
            case PRICE_LOW -> "Price: low to high";
            case PRICE_HIGH -> "Price: high to low";
        };
        return new ItemBuilder(Material.HOPPER)
                .name("<aqua>Sort")
                .lore("<gray>Current: <white>" + label, "", "<yellow>Click to change")
                .build();
    }

    private ItemStack navIcon(Material material, String name, boolean enabled) {
        ItemBuilder builder = new ItemBuilder(material).name(name);
        if (!enabled) {
            builder.lore("<dark_gray>None");
        }
        return builder.build();
    }

    private ItemStack infoIcon(int total, int page, int maxPage) {
        return new ItemBuilder(Material.BOOK)
                .name("<aqua>Auction House")
                .lore("<gray>Listings: <white>" + total, "<gray>Page: <white>" + (page + 1) + "/" + (maxPage + 1))
                .build();
    }

    private int maxPage(int total) {
        return Math.max(0, (int) Math.ceil(total / (double) PAGE_SIZE) - 1);
    }
}
