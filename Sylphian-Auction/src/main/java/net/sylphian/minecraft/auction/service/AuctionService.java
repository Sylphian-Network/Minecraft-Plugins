package net.sylphian.minecraft.auction.service;

import net.sylphian.minecraft.auction.config.AuctionConfig;
import net.sylphian.minecraft.auction.db.api.IAuctionListingRepository;
import net.sylphian.minecraft.auction.db.api.IAuctionMailboxRepository;
import net.sylphian.minecraft.auction.db.models.AuctionListing;
import net.sylphian.minecraft.auction.db.models.MailboxEntry;
import net.sylphian.minecraft.auction.model.ListingStatus;
import net.sylphian.minecraft.auction.model.MailReason;
import net.sylphian.minecraft.auction.service.AuctionResults.BuyOutcome;
import net.sylphian.minecraft.auction.service.AuctionResults.BuyResult;
import net.sylphian.minecraft.auction.service.AuctionResults.CancelOutcome;
import net.sylphian.minecraft.auction.service.AuctionResults.CollectOutcome;
import net.sylphian.minecraft.auction.service.AuctionResults.ListOutcome;
import net.sylphian.minecraft.auction.service.AuctionResults.ListResult;
import net.sylphian.minecraft.economy.api.EconomyAPI;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

/**
 * Business logic for the auction house.
 *
 * <p>Purchase is a saga over two independent transactional resources (the auction database and the
 * economy) with no distributed transaction. The listing row is the journal: an atomic claim
 * (ACTIVE -&gt; LOCKED) prevents double-buys across servers, and the {@code buyer_paid} /
 * {@code seller_paid} markers let {@link #resumeSale} finish a purchase that a crash interrupted.
 * Item delivery is idempotent via the mailbox's unique key, so recovery never duplicates items.</p>
 */
public class AuctionService {

    private final MainThreadExecutor mainThread;
    private final IAuctionListingRepository listings;
    private final IAuctionMailboxRepository mailbox;
    private final EconomyAPI economy;
    private final Logger logger;

    private volatile AuctionConfig config;

    public AuctionService(MainThreadExecutor mainThread, Logger logger, IAuctionListingRepository listings,
                          IAuctionMailboxRepository mailbox, EconomyAPI economy, AuctionConfig config) {
        this.mainThread = mainThread;
        this.listings = listings;
        this.mailbox = mailbox;
        this.economy = economy;
        this.config = config;
        this.logger = logger;
    }

    /** Replaces the live config after a reload. */
    public void setConfig(AuctionConfig config) {
        this.config = config;
    }

    /** @return the live config snapshot */
    public AuctionConfig config() {
        return config;
    }

    /**
     * Attempts to buy a listing. Debits the buyer, credits the seller (net of tax), and delivers the
     * item to the buyer's mailbox, all guarded so at most one buyer can ever win a given listing.
     *
     * @param buyer     the purchasing player
     * @param listingId the listing to buy
     * @return the outcome
     */
    public CompletableFuture<BuyResult> buy(UUID buyer, UUID listingId) {
        return listings.findById(listingId).thenCompose(opt -> {
            if (opt.isEmpty()) {
                return done(BuyResult.of(BuyOutcome.NOT_AVAILABLE));
            }
            AuctionListing listing = opt.get();
            if (listing.status() != ListingStatus.ACTIVE || listing.expiresAt() <= now()) {
                return done(BuyResult.of(BuyOutcome.NOT_AVAILABLE));
            }
            if (listing.sellerUuid().equals(buyer)) {
                return done(new BuyResult(BuyOutcome.CANNOT_BUY_OWN, listing));
            }
            return listings.claim(listingId, buyer).thenCompose(claimed -> {
                if (!claimed) {
                    return done(BuyResult.of(BuyOutcome.NOT_AVAILABLE));
                }
                return economy.withdraw(buyer, listing.price()).thenCompose(paid -> {
                    if (!paid) {
                        return listings.unlock(listingId)
                                .thenApply(u -> new BuyResult(BuyOutcome.INSUFFICIENT_FUNDS, listing));
                    }
                    return listings.markBuyerPaid(listingId)
                            .thenCompose(v -> depositSeller(listing))
                            .thenCompose(v -> listings.markSellerPaid(listingId))
                            .thenCompose(v -> mailbox.insert(buyer, listing.itemData(), MailReason.PURCHASED, listingId))
                            .thenCompose(v -> listings.markSold(listingId))
                            .thenApply(v -> new BuyResult(BuyOutcome.SUCCESS, listing));
                });
            });
        });
    }

    /**
     * Lists the seller's held item for a fixed price. Removes the item on the main thread, charges the
     * listing fee, and persists the listing; any failure returns the item to the seller's mailbox and
     * refunds the fee.
     *
     * @param seller          the listing player
     * @param price           the total buy-now price (already range-validated by the caller)
     * @param durationSeconds the listing lifetime
     * @return the outcome
     */
    public CompletableFuture<ListResult> createListing(Player seller, BigDecimal price, long durationSeconds) {
        UUID sellerId = seller.getUniqueId();
        AuctionConfig cfg = this.config;
        return listings.countBySeller(sellerId).thenCompose(count -> {
            if (count >= cfg.maxActiveListings()) {
                return done(ListResult.of(ListOutcome.TOO_MANY));
            }
            return removeHeldItem(seller).thenCompose(item -> {
                if (item == null) {
                    return done(ListResult.of(ListOutcome.NO_ITEM));
                }
                byte[] data = ItemCodec.serialize(item);
                String material = item.getType().name();
                String display = ItemCodec.displayName(item);
                int quantity = item.getAmount();
                BigDecimal fee = cfg.listingFee(price);

                CompletableFuture<Boolean> feeStep = fee.signum() > 0
                        ? economy.withdraw(sellerId, fee)
                        : CompletableFuture.completedFuture(Boolean.TRUE);

                return feeStep.thenCompose(paid -> {
                    if (!paid) {
                        return mailbox.insert(sellerId, data, MailReason.RETURNED, null)
                                .thenApply(v -> ListResult.of(ListOutcome.CANT_AFFORD_FEE));
                    }
                    UUID listingId = UUID.randomUUID();
                    return listings.insert(listingId, sellerId, seller.getName(), data, material, display,
                                    quantity, price, durationSeconds)
                            .handle((v, ex) -> ex)
                            .thenCompose(ex -> {
                                if (ex == null) {
                                    return CompletableFuture.completedFuture(new ListResult(ListOutcome.SUCCESS, fee, display));
                                }
                                logger.warning("Listing insert failed for " + seller.getName() + ", refunding: " + ex.getMessage());
                                CompletableFuture<Void> refund = fee.signum() > 0
                                        ? economy.deposit(sellerId, fee)
                                        : CompletableFuture.completedFuture(null);
                                return refund
                                        .thenCompose(x -> mailbox.insert(sellerId, data, MailReason.RETURNED, null))
                                        .thenApply(x -> ListResult.of(ListOutcome.ERROR));
                            });
                });
            });
        });
    }

    /**
     * Cancels a seller's own active listing and returns the item to their mailbox.
     *
     * @param listingId the listing
     * @param seller    the requesting seller
     * @return the outcome
     */
    public CompletableFuture<CancelOutcome> cancelListing(UUID listingId, UUID seller) {
        return listings.findById(listingId).thenCompose(opt -> {
            if (opt.isEmpty()) {
                return done(CancelOutcome.NOT_FOUND);
            }
            AuctionListing listing = opt.get();
            if (!listing.sellerUuid().equals(seller)) {
                return done(CancelOutcome.NOT_OWNER);
            }
            if (listing.status() != ListingStatus.ACTIVE) {
                return done(CancelOutcome.NOT_CANCELLABLE);
            }
            return listings.cancel(listingId, seller).thenCompose(cancelled -> {
                if (!cancelled) {
                    return done(CancelOutcome.NOT_CANCELLABLE);
                }
                return mailbox.insert(seller, listing.itemData(), MailReason.RETURNED, listingId)
                        .thenApply(v -> CancelOutcome.SUCCESS);
            });
        });
    }

    /**
     * Administratively removes an active listing, returning the item to the seller's mailbox.
     *
     * @param listingId the listing
     * @return the outcome
     */
    public CompletableFuture<CancelOutcome> adminRemove(UUID listingId) {
        return listings.findById(listingId).thenCompose(opt -> {
            if (opt.isEmpty()) {
                return done(CancelOutcome.NOT_FOUND);
            }
            AuctionListing listing = opt.get();
            if (listing.status() != ListingStatus.ACTIVE) {
                return done(CancelOutcome.NOT_CANCELLABLE);
            }
            return listings.cancelActive(listingId).thenCompose(cancelled -> {
                if (!cancelled) {
                    return done(CancelOutcome.NOT_CANCELLABLE);
                }
                return mailbox.insert(listing.sellerUuid(), listing.itemData(), MailReason.RETURNED, listingId)
                        .thenApply(v -> CancelOutcome.SUCCESS);
            });
        });
    }

    /**
     * Delivers a mailbox item into the player's inventory. The item is atomically claimed before
     * delivery; anything that does not fit is put straight back into the mailbox.
     *
     * @param player the collecting player
     * @param mailId the mailbox entry
     * @return the outcome
     */
    public CompletableFuture<CollectOutcome> collect(Player player, UUID mailId) {
        UUID ownerId = player.getUniqueId();
        return mailbox.findById(mailId).thenCompose(opt -> {
            if (opt.isEmpty() || !opt.get().ownerUuid().equals(ownerId)) {
                return done(CollectOutcome.NOT_FOUND);
            }
            MailboxEntry entry = opt.get();
            return mailbox.delete(mailId, ownerId).thenCompose(deleted -> {
                if (!deleted) {
                    return done(CollectOutcome.NOT_FOUND);
                }
                ItemStack item = ItemCodec.deserialize(entry.itemData()).orElse(null);
                if (item == null) {
                    logger.severe("Discarded corrupt mailbox item " + mailId + " for " + ownerId);
                    return done(CollectOutcome.CORRUPT);
                }
                return giveItem(player, entry, item);
            });
        });
    }

    /**
     * Finishes a purchase that a crash left locked-but-paid: credits the seller if needed, delivers
     * the item (idempotently), and marks the listing sold. Invoked by the maintenance recovery sweep.
     *
     * @param listing the locked listing to resolve
     * @return a future that completes when the sale is settled
     */
    public CompletableFuture<Void> resumeSale(AuctionListing listing) {
        UUID id = listing.listingId();
        UUID buyer = listing.buyerUuid();
        if (buyer == null) {
            return listings.unlock(id).thenApply(x -> null);
        }
        CompletableFuture<Void> ensureSeller = listing.sellerPaid()
                ? CompletableFuture.completedFuture(null)
                : depositSeller(listing).thenCompose(v -> listings.markSellerPaid(id));
        return ensureSeller
                .thenCompose(v -> mailbox.insert(buyer, listing.itemData(), MailReason.PURCHASED, id))
                .thenCompose(v -> listings.markSold(id))
                .<Void>thenApply(x -> null)
                .exceptionally(ex -> {
                    logger.warning("Failed to resume sale " + id + ": " + ex.getMessage());
                    return null;
                });
    }

    private CompletableFuture<CollectOutcome> giveItem(Player player, MailboxEntry entry, ItemStack item) {
        CompletableFuture<CollectOutcome> future = new CompletableFuture<>();
        mainThread.run(() -> {
            Map<Integer, ItemStack> leftover = player.getInventory().addItem(item);
            if (leftover.isEmpty()) {
                future.complete(CollectOutcome.SUCCESS);
                return;
            }
            // Return only the un-added remainder so a partial delivery can never duplicate items.
            ItemStack remainder = leftover.values().iterator().next();
            mailbox.insert(entry.ownerUuid(), ItemCodec.serialize(remainder), entry.reason(), entry.sourceListing())
                    .whenComplete((v, ex) -> {
                        if (ex != null) {
                            logger.severe("Failed to return undelivered mail item for " + entry.ownerUuid() + ": " + ex.getMessage());
                        }
                        future.complete(CollectOutcome.INVENTORY_FULL);
                    });
        });
        return future;
    }

    private CompletableFuture<@Nullable ItemStack> removeHeldItem(Player seller) {
        CompletableFuture<ItemStack> future = new CompletableFuture<>();
        mainThread.run(() -> {
            ItemStack hand = seller.getInventory().getItemInMainHand();
            if (hand.getType().isAir() || config.blacklistedMaterials().contains(hand.getType())) {
                future.complete(null);
                return;
            }
            ItemStack copy = hand.clone();
            seller.getInventory().setItemInMainHand(null);
            future.complete(copy);
        });
        return future;
    }

    private CompletableFuture<Void> depositSeller(AuctionListing listing) {
        BigDecimal net = config.sellerProceeds(listing.price());
        if (net.signum() <= 0) {
            return CompletableFuture.completedFuture(null);
        }
        return economy.deposit(listing.sellerUuid(), net);
    }

    private static <T> CompletableFuture<T> done(T value) {
        return CompletableFuture.completedFuture(value);
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }
}
