package net.sylphian.minecraft.auction;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.sylphian.minecraft.auction.command.AuctionCommand;
import net.sylphian.minecraft.auction.config.AuctionConfig;
import net.sylphian.minecraft.auction.db.migrations.Migration001CreateAuctionListings;
import net.sylphian.minecraft.auction.db.migrations.Migration002CreateAuctionMailbox;
import net.sylphian.minecraft.auction.db.repositories.AuctionListingRepository;
import net.sylphian.minecraft.auction.db.repositories.AuctionMailboxRepository;
import net.sylphian.minecraft.auction.gui.AuctionBrowseMenu;
import net.sylphian.minecraft.auction.gui.AuctionConfirmMenu;
import net.sylphian.minecraft.auction.gui.CollectionMenu;
import net.sylphian.minecraft.auction.gui.MyListingsMenu;
import net.sylphian.minecraft.auction.listener.AuctionMenuListener;
import net.sylphian.minecraft.auction.service.AuctionMaintenanceTask;
import net.sylphian.minecraft.auction.service.AuctionService;
import net.sylphian.minecraft.database.DatabaseService;
import net.sylphian.minecraft.economy.api.EconomyProvider;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * Main plugin class for Sylphian-Auction: a fixed-price, cross-server player marketplace built on the
 * shared economy and item registry.
 */
public final class SylphianAuction extends JavaPlugin {

    private AuctionService service;
    private AuctionMaintenanceTask maintenanceTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        if (!EconomyProvider.isAvailable()) {
            getLogger().severe("Sylphian-Economy is not available. Disabling Sylphian-Auction.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        AuctionConfig config = AuctionConfig.from(getConfig(), getLogger());

        DatabaseService.registerMigrations(List.of(
                new Migration001CreateAuctionListings(),
                new Migration002CreateAuctionMailbox()));
        DatabaseService.runMigrations("Sylphian-Auction", getLogger());

        AuctionListingRepository listingRepository = new AuctionListingRepository(DatabaseService.getJdbi(), DatabaseService.getExecutor());
        AuctionMailboxRepository mailboxRepository = new AuctionMailboxRepository(DatabaseService.getJdbi(), DatabaseService.getExecutor());

        this.service = new AuctionService(
                task -> getServer().getScheduler().runTask(this, task), getLogger(),
                listingRepository, mailboxRepository, EconomyProvider.get(), config);

        AuctionBrowseMenu browseMenu = new AuctionBrowseMenu(this, listingRepository);
        AuctionConfirmMenu confirmMenu = new AuctionConfirmMenu(this, service, browseMenu);
        browseMenu.setConfirmMenu(confirmMenu);
        MyListingsMenu myListingsMenu = new MyListingsMenu(this, listingRepository, service);
        CollectionMenu collectionMenu = new CollectionMenu(this, mailboxRepository, service);

        getServer().getPluginManager().registerEvents(new AuctionMenuListener(), this);

        this.maintenanceTask = new AuctionMaintenanceTask(this, DatabaseService.getJdbi(), DatabaseService.getExecutor(), service, config);
        maintenanceTask.start();
        maintenanceTask.runNow();

        new AuctionCommand(service, listingRepository, browseMenu, myListingsMenu, collectionMenu, this, this::reload).register();

        getLogger().info("Sylphian-Auction initialised.");
    }

    /**
     * Re-reads {@code config.yml} and applies the new settings to the live services.
     * On any failure the previous configuration is kept and the error is reported.
     *
     * @param sender the command sender to notify, or {@code null} for a silent reload
     */
    public void reload(CommandSender sender) {
        try {
            reloadConfig();
            AuctionConfig fresh = AuctionConfig.from(getConfig(), getLogger());
            service.setConfig(fresh);
            maintenanceTask.setConfig(fresh);
            getLogger().info("Configuration reloaded.");
            if (sender != null) sender.sendMessage(Component.text("Auction config reloaded.", NamedTextColor.GREEN));
        } catch (Exception e) {
            getLogger().severe("Reload failed, keeping old config: " + e.getMessage());
            if (sender != null) sender.sendMessage(Component.text("Reload failed, see console.", NamedTextColor.RED));
        }
    }

    @Override
    public void onDisable() {
        if (maintenanceTask != null) {
            maintenanceTask.stop();
        }
        getLogger().info("Sylphian-Auction disabled.");
    }
}
