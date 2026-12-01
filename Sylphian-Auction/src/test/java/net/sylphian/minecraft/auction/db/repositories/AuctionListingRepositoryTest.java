package net.sylphian.minecraft.auction.db.repositories;

import net.sylphian.minecraft.auction.db.migrations.Migration001CreateAuctionListings;
import net.sylphian.minecraft.auction.db.models.AuctionListing;
import net.sylphian.minecraft.auction.model.BrowseSort;
import net.sylphian.minecraft.auction.model.ListingStatus;
import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.sqlobject.SqlObjectPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Exercises the listings SQL (atomic claim, conditional transitions, expiry filter) against H2. */
class AuctionListingRepositoryTest {

    private final byte[] item = {9, 8, 7};

    private AuctionListingRepository repository;

    @BeforeEach
    void setUp() {
        Jdbi jdbi = Jdbi.create("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MariaDB;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
                .installPlugin(new SqlObjectPlugin());
        jdbi.useHandle(handle -> new Migration001CreateAuctionListings().up(handle));
        repository = new AuctionListingRepository(jdbi, new DirectExecutorService());
    }

    private UUID insertActive(UUID seller, BigDecimal price, long duration) {
        UUID id = UUID.randomUUID();
        repository.insert(id, seller, "Seller", item, "STONE", "Stone", 1, price, duration).join();
        return id;
    }

    @Test
    void insertAndFindByIdRoundTrips() {
        UUID seller = UUID.randomUUID();
        UUID id = insertActive(seller, new BigDecimal("100.00"), 3600);

        AuctionListing listing = repository.findById(id).join().orElseThrow();
        assertThat(listing.sellerUuid()).isEqualTo(seller);
        assertThat(listing.status()).isEqualTo(ListingStatus.ACTIVE);
        assertThat(listing.price()).isEqualByComparingTo("100.00");
        assertThat(listing.itemData()).containsExactly(item);
        assertThat(listing.buyerUuid()).isNull();
    }

    @Test
    void activeQueriesExcludeExpiredListings() {
        insertActive(UUID.randomUUID(), new BigDecimal("10.00"), 3600);
        insertActive(UUID.randomUUID(), new BigDecimal("20.00"), 3600);
        insertActive(UUID.randomUUID(), new BigDecimal("30.00"), -100); // already expired

        assertThat(repository.countActive().join()).isEqualTo(2);
        assertThat(repository.findActive(BrowseSort.NEWEST, 10, 0).join()).hasSize(2);
    }

    @Test
    void findActiveHonoursPriceSort() {
        insertActive(UUID.randomUUID(), new BigDecimal("100.00"), 3600);
        insertActive(UUID.randomUUID(), new BigDecimal("50.00"), 3600);

        List<AuctionListing> lowFirst = repository.findActive(BrowseSort.PRICE_LOW, 10, 0).join();
        assertThat(lowFirst.get(0).price()).isEqualByComparingTo("50.00");
        assertThat(lowFirst.get(1).price()).isEqualByComparingTo("100.00");
    }

    @Test
    void claimIsWonByExactlyOneBuyer() {
        UUID id = insertActive(UUID.randomUUID(), new BigDecimal("100.00"), 3600);
        UUID buyerA = UUID.randomUUID();
        UUID buyerB = UUID.randomUUID();

        assertThat(repository.claim(id, buyerA).join()).isTrue();
        assertThat(repository.claim(id, buyerB).join()).isFalse();

        AuctionListing locked = repository.findById(id).join().orElseThrow();
        assertThat(locked.status()).isEqualTo(ListingStatus.LOCKED);
        assertThat(locked.buyerUuid()).isEqualTo(buyerA);
    }

    @Test
    void claimRejectsExpiredListing() {
        UUID id = insertActive(UUID.randomUUID(), new BigDecimal("100.00"), -100);
        assertThat(repository.claim(id, UUID.randomUUID()).join()).isFalse();
    }

    @Test
    void unlockRevertsLockedToActive() {
        UUID id = insertActive(UUID.randomUUID(), new BigDecimal("100.00"), 3600);
        repository.claim(id, UUID.randomUUID()).join();

        assertThat(repository.unlock(id).join()).isTrue();
        AuctionListing listing = repository.findById(id).join().orElseThrow();
        assertThat(listing.status()).isEqualTo(ListingStatus.ACTIVE);
        assertThat(listing.buyerUuid()).isNull();
    }

    @Test
    void markSoldOnlyTransitionsFromLocked() {
        UUID id = insertActive(UUID.randomUUID(), new BigDecimal("100.00"), 3600);

        assertThat(repository.markSold(id).join()).isFalse();
        repository.claim(id, UUID.randomUUID()).join();
        assertThat(repository.markSold(id).join()).isTrue();
        assertThat(repository.markSold(id).join()).isFalse();
        assertThat(repository.findById(id).join().orElseThrow().status()).isEqualTo(ListingStatus.SOLD);
    }

    @Test
    void cancelRequiresOwnerAndActive() {
        UUID seller = UUID.randomUUID();
        UUID id = insertActive(seller, new BigDecimal("100.00"), 3600);

        assertThat(repository.cancel(id, UUID.randomUUID()).join()).isFalse();
        assertThat(repository.cancel(id, seller).join()).isTrue();
        assertThat(repository.cancel(id, seller).join()).isFalse();
        assertThat(repository.findById(id).join().orElseThrow().status()).isEqualTo(ListingStatus.CANCELLED);
    }

    @Test
    void countBySellerCountsLiveListings() {
        UUID seller = UUID.randomUUID();
        insertActive(seller, new BigDecimal("10.00"), 3600);
        UUID locked = insertActive(seller, new BigDecimal("20.00"), 3600);
        repository.claim(locked, UUID.randomUUID()).join();
        insertActive(UUID.randomUUID(), new BigDecimal("30.00"), 3600); // different seller

        assertThat(repository.countBySeller(seller).join()).isEqualTo(2);
    }

    /** Runs tasks on the calling thread so futures complete synchronously. */
    private static final class DirectExecutorService extends AbstractExecutorService {
        @Override public void execute(Runnable command) { command.run(); }
        @Override public void shutdown() { }
        @Override public List<Runnable> shutdownNow() { return List.of(); }
        @Override public boolean isShutdown() { return false; }
        @Override public boolean isTerminated() { return false; }
        @Override public boolean awaitTermination(long timeout, TimeUnit unit) { return false; }
    }
}
