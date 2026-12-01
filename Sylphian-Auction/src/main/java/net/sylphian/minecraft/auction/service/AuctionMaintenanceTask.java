package net.sylphian.minecraft.auction.service;

import net.sylphian.minecraft.auction.config.AuctionConfig;
import net.sylphian.minecraft.auction.db.dao.AuctionListingDao;
import net.sylphian.minecraft.auction.db.dao.AuctionMailboxDao;
import net.sylphian.minecraft.auction.db.models.AuctionListing;
import net.sylphian.minecraft.auction.db.repositories.AuctionListingRepository;
import net.sylphian.minecraft.auction.model.MailReason;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.jdbi.v3.core.Handle;
import org.jdbi.v3.core.Jdbi;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.logging.Logger;

/**
 * Periodically expires due listings and recovers sales that a crash left mid-flight.
 *
 * <p>Every server runs this, so each tick first tries to become the sole worker with a non-blocking
 * MariaDB advisory lock; only the holder sweeps, giving automatic cross-server leader election with
 * no duplicate processing.</p>
 */
public class AuctionMaintenanceTask {

    private static final String LOCK_NAME = "sylphian_auction_maintenance";
    private static final int BATCH = 200;

    private final JavaPlugin plugin;
    private final Jdbi jdbi;
    private final ExecutorService executor;
    private final AuctionService service;
    private final Logger logger;

    private volatile AuctionConfig config;
    private @Nullable BukkitTask task;

    public AuctionMaintenanceTask(JavaPlugin plugin, Jdbi jdbi, ExecutorService executor,
                                  AuctionService service, AuctionConfig config) {
        this.plugin = plugin;
        this.jdbi = jdbi;
        this.executor = executor;
        this.service = service;
        this.config = config;
        this.logger = plugin.getLogger();
    }

    /** Schedules the repeating sweep, replacing any existing schedule. Must run on the main thread. */
    public void start() {
        stop();
        long period = Math.max(1, config.maintenanceInterval()) * 20L;
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, period, period);
    }

    /** Cancels the repeating sweep. */
    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    /** Runs a single sweep immediately (used once on enable to recover any interrupted sales). */
    public void runNow() {
        tick();
    }

    /** Applies a fresh config and reschedules if running (the interval may have changed). */
    public void setConfig(AuctionConfig config) {
        this.config = config;
        if (task != null) {
            start();
        }
    }

    private void tick() {
        CompletableFuture.runAsync(this::sweep, executor).exceptionally(ex -> {
            logger.warning("Auction maintenance sweep failed: " + ex.getMessage());
            return null;
        });
    }

    private void sweep() {
        List<AuctionListing> toResume = new ArrayList<>();
        jdbi.useHandle(handle -> {
            if (!acquireLock(handle)) {
                return;
            }
            try {
                long now = Instant.now().getEpochSecond();
                AuctionListingDao listingDao = handle.attach(AuctionListingDao.class);
                AuctionMailboxDao mailboxDao = handle.attach(AuctionMailboxDao.class);

                for (AuctionListingDao.ListingRow row : listingDao.findExpired(now, BATCH)) {
                    if (listingDao.markExpired(row.listingId()) == 1) {
                        mailboxDao.insert(UUID.randomUUID().toString(), row.sellerUuid(), row.itemData(),
                                MailReason.EXPIRED.name(), row.listingId(), now);
                    }
                }

                long cutoff = now - config.lockGraceSeconds();
                for (AuctionListingDao.ListingRow row : listingDao.findStaleLocked(cutoff, BATCH)) {
                    if (!row.buyerPaid()) {
                        listingDao.unlock(row.listingId());
                        logger.warning("Reverted stale unpaid lock on listing " + row.listingId()
                                + " (buyer may need reconciliation).");
                    } else if (listingDao.bumpLock(row.listingId(), now) == 1) {
                        toResume.add(AuctionListingRepository.toModel(row));
                    }
                }
            } finally {
                releaseLock(handle);
            }
        });

        for (AuctionListing listing : toResume) {
            service.resumeSale(listing);
        }
    }

    private boolean acquireLock(Handle handle) {
        Integer locked = handle.createQuery("SELECT GET_LOCK(:name, 0)")
                .bind("name", LOCK_NAME)
                .mapTo(Integer.class)
                .one();
        return locked != null && locked == 1;
    }

    private void releaseLock(Handle handle) {
        handle.createQuery("SELECT RELEASE_LOCK(:name)")
                .bind("name", LOCK_NAME)
                .mapTo(Integer.class)
                .one();
    }
}
