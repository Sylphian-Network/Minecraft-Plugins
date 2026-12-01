package net.sylphian.minecraft.auction.command;

import net.kyori.adventure.text.minimessage.MiniMessage;
import net.sylphian.minecraft.auction.db.api.IAuctionListingRepository;
import net.sylphian.minecraft.auction.gui.AuctionBrowseMenu;
import net.sylphian.minecraft.auction.gui.CollectionMenu;
import net.sylphian.minecraft.auction.gui.MyListingsMenu;
import net.sylphian.minecraft.auction.service.AuctionService;
import org.bukkit.plugin.java.JavaPlugin;

/** Shared services and helpers passed to every {@code /ah} subcommand. */
public record AuctionCommandContext(AuctionService service, IAuctionListingRepository listings,
                                    AuctionBrowseMenu browseMenu, MyListingsMenu myListingsMenu,
                                    CollectionMenu collectionMenu, JavaPlugin plugin) {

    /** Shared MiniMessage serializer for authoring player-facing text. */
    public static final MiniMessage MINI = MiniMessage.miniMessage();
}
