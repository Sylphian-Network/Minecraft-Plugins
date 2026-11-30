package net.sylphian.minecraft.auction.db.repositories;

import net.sylphian.minecraft.auction.db.api.IAuctionListingRepository;
import net.sylphian.minecraft.auction.db.dao.AuctionListingDao;
import net.sylphian.minecraft.auction.db.models.AuctionListing;
import net.sylphian.minecraft.auction.model.BrowseSort;
import net.sylphian.minecraft.auction.model.ListingStatus;
import org.jdbi.v3.core.Jdbi;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;

/** JDBI-backed async implementation of {@link IAuctionListingRepository}. */
public class AuctionListingRepository implements IAuctionListingRepository {

    private final Jdbi jdbi;
    private final ExecutorService executor;

    public AuctionListingRepository(Jdbi jdbi, ExecutorService executor) {
        this.jdbi = jdbi;
        this.executor = executor;
    }

    @Override
    public CompletableFuture<Optional<AuctionListing>> findById(UUID id) {
        return CompletableFuture.supplyAsync(() ->
                jdbi.withExtension(AuctionListingDao.class, dao ->
                        dao.findById(id.toString()).map(AuctionListingRepository::toModel)), executor);
    }

    @Override
    public CompletableFuture<List<AuctionListing>> findActive(BrowseSort sort, int limit, int offset) {
        long now = now();
        return CompletableFuture.supplyAsync(() ->
                jdbi.withExtension(AuctionListingDao.class, dao ->
                        dao.findActive(sort.orderClause(), now, limit, offset).stream()
                                .map(AuctionListingRepository::toModel).toList()), executor);
    }

    @Override
    public CompletableFuture<Integer> countActive() {
        long now = now();
        return CompletableFuture.supplyAsync(() ->
                jdbi.withExtension(AuctionListingDao.class, dao -> dao.countActive(now)), executor);
    }

    @Override
    public CompletableFuture<List<AuctionListing>> findBySeller(UUID seller) {
        return CompletableFuture.supplyAsync(() ->
                jdbi.withExtension(AuctionListingDao.class, dao ->
                        dao.findBySeller(seller.toString()).stream()
                                .map(AuctionListingRepository::toModel).toList()), executor);
    }

    @Override
    public CompletableFuture<Integer> countBySeller(UUID seller) {
        return CompletableFuture.supplyAsync(() ->
                jdbi.withExtension(AuctionListingDao.class, dao -> dao.countBySeller(seller.toString())), executor);
    }

    @Override
    public CompletableFuture<Void> insert(UUID id, UUID seller, String sellerName, byte[] itemData, String material,
                                          String display, int quantity, BigDecimal price, long durationSeconds) {
        long now = now();
        long expiresAt = now + durationSeconds;
        return CompletableFuture.runAsync(() ->
                jdbi.useExtension(AuctionListingDao.class, dao ->
                        dao.insert(id.toString(), seller.toString(), sellerName, itemData, material, display,
                                quantity, price, now, expiresAt)), executor);
    }

    @Override
    public CompletableFuture<Boolean> claim(UUID id, UUID buyer) {
        long now = now();
        return CompletableFuture.supplyAsync(() ->
                jdbi.withExtension(AuctionListingDao.class, dao -> dao.claim(id.toString(), buyer.toString(), now) == 1), executor);
    }

    @Override
    public CompletableFuture<Void> markBuyerPaid(UUID id) {
        return CompletableFuture.runAsync(() ->
                jdbi.useExtension(AuctionListingDao.class, dao -> dao.markBuyerPaid(id.toString())), executor);
    }

    @Override
    public CompletableFuture<Void> markSellerPaid(UUID id) {
        return CompletableFuture.runAsync(() ->
                jdbi.useExtension(AuctionListingDao.class, dao -> dao.markSellerPaid(id.toString())), executor);
    }

    @Override
    public CompletableFuture<Boolean> unlock(UUID id) {
        return CompletableFuture.supplyAsync(() ->
                jdbi.withExtension(AuctionListingDao.class, dao -> dao.unlock(id.toString()) == 1), executor);
    }

    @Override
    public CompletableFuture<Boolean> markSold(UUID id) {
        return CompletableFuture.supplyAsync(() ->
                jdbi.withExtension(AuctionListingDao.class, dao -> dao.markSold(id.toString()) == 1), executor);
    }

    @Override
    public CompletableFuture<Boolean> cancel(UUID id, UUID seller) {
        return CompletableFuture.supplyAsync(() ->
                jdbi.withExtension(AuctionListingDao.class, dao -> dao.cancel(id.toString(), seller.toString()) == 1), executor);
    }

    @Override
    public CompletableFuture<Boolean> cancelActive(UUID id) {
        return CompletableFuture.supplyAsync(() ->
                jdbi.withExtension(AuctionListingDao.class, dao -> dao.cancelActive(id.toString()) == 1), executor);
    }

    /** Maps a raw listings row to the domain model. Shared with the maintenance sweep. */
    public static AuctionListing toModel(AuctionListingDao.ListingRow row) {
        return new AuctionListing(
                UUID.fromString(row.listingId()),
                UUID.fromString(row.sellerUuid()),
                row.sellerName(),
                row.itemData(),
                row.itemMaterial(),
                row.itemDisplay(),
                row.quantity(),
                row.price(),
                ListingStatus.valueOf(row.status()),
                row.buyerUuid() == null ? null : UUID.fromString(row.buyerUuid()),
                row.buyerPaid(),
                row.sellerPaid(),
                row.lockedAt(),
                row.createdAt(),
                row.expiresAt());
    }

    private static long now() {
        return Instant.now().getEpochSecond();
    }
}
