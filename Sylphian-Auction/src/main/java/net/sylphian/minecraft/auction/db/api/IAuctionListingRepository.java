package net.sylphian.minecraft.auction.db.api;

import net.sylphian.minecraft.auction.db.models.AuctionListing;
import net.sylphian.minecraft.auction.model.BrowseSort;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Async persistence for auction listings. The state-changing methods return {@code true} only for
 * the single caller that wins the conditional transition, which is how buys stay safe across servers.
 */
public interface IAuctionListingRepository {

    /** Finds a listing by id. */
    CompletableFuture<Optional<AuctionListing>> findById(UUID id);

    /** Returns a page of buyable listings in the given order. */
    CompletableFuture<List<AuctionListing>> findActive(BrowseSort sort, int limit, int offset);

    /** Counts buyable listings. */
    CompletableFuture<Integer> countActive();

    /** Returns a seller's live listings. */
    CompletableFuture<List<AuctionListing>> findBySeller(UUID seller);

    /** Counts a seller's live listings. */
    CompletableFuture<Integer> countBySeller(UUID seller);

    /** Inserts a new active listing that expires {@code durationSeconds} from now. */
    CompletableFuture<Void> insert(UUID id, UUID seller, String sellerName, byte[] itemData, String material,
                                   String display, int quantity, BigDecimal price, long durationSeconds);

    /** Atomically claims an active, unexpired listing for a buyer. */
    CompletableFuture<Boolean> claim(UUID id, UUID buyer);

    /** Records that the buyer has been debited. */
    CompletableFuture<Void> markBuyerPaid(UUID id);

    /** Records that the seller has been credited. */
    CompletableFuture<Void> markSellerPaid(UUID id);

    /** Reverts a locked listing to active (buyer could not pay). */
    CompletableFuture<Boolean> unlock(UUID id);

    /** Finalises a locked listing as sold. */
    CompletableFuture<Boolean> markSold(UUID id);

    /** Cancels a seller's own active listing. */
    CompletableFuture<Boolean> cancel(UUID id, UUID seller);

    /** Cancels any active listing (administrative). */
    CompletableFuture<Boolean> cancelActive(UUID id);
}
