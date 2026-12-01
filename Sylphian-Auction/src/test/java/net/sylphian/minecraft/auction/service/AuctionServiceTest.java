package net.sylphian.minecraft.auction.service;

import net.sylphian.minecraft.auction.config.AuctionConfig;
import net.sylphian.minecraft.auction.db.migrations.Migration001CreateAuctionListings;
import net.sylphian.minecraft.auction.db.migrations.Migration002CreateAuctionMailbox;
import net.sylphian.minecraft.auction.db.models.AuctionListing;
import net.sylphian.minecraft.auction.db.repositories.AuctionListingRepository;
import net.sylphian.minecraft.auction.db.repositories.AuctionMailboxRepository;
import net.sylphian.minecraft.auction.model.ListingStatus;
import net.sylphian.minecraft.auction.service.AuctionResults.BuyOutcome;
import net.sylphian.minecraft.auction.service.AuctionResults.BuyResult;
import net.sylphian.minecraft.auction.service.AuctionResults.CancelOutcome;
import net.sylphian.minecraft.economy.api.EconomyAPI;
import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.sqlobject.SqlObjectPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import static org.assertj.core.api.Assertions.assertThat;

/** Exercises the purchase saga end to end against real SQL (H2) with an in-memory economy. */
class AuctionServiceTest {

    private final byte[] item = {4, 2};
    private final UUID seller = UUID.randomUUID();

    private AuctionListingRepository listings;
    private AuctionMailboxRepository mailbox;
    private FakeEconomy economy;
    private AuctionService service;

    @BeforeEach
    void setUp() {
        Jdbi jdbi = Jdbi.create("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MariaDB;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
                .installPlugin(new SqlObjectPlugin());
        jdbi.useHandle(handle -> {
            new Migration001CreateAuctionListings().up(handle);
            new Migration002CreateAuctionMailbox().up(handle);
        });
        DirectExecutorService direct = new DirectExecutorService();
        listings = new AuctionListingRepository(jdbi, direct);
        mailbox = new AuctionMailboxRepository(jdbi, direct);
        economy = new FakeEconomy();

        AuctionConfig config = new AuctionConfig(
                new BigDecimal("2.00"), new BigDecimal("10.00"), new BigDecimal("5000.00"),
                new BigDecimal("5.00"), new BigDecimal("1.00"), new BigDecimal("1000000.00"),
                3600, 604800, List.of(3600L), 24, 30, 120, Set.of());
        service = new AuctionService(Runnable::run, Logger.getLogger("test"), listings, mailbox, economy, config);
    }

    private UUID insertActive(BigDecimal price) {
        UUID id = UUID.randomUUID();
        listings.insert(id, seller, "Seller", item, "STONE", "Stone", 1, price, 3600).join();
        return id;
    }

    @Test
    void buySuccessMovesMoneyNetOfTaxAndDeliversItem() {
        UUID buyer = UUID.randomUUID();
        economy.seed(buyer, "1000.00");
        UUID id = insertActive(new BigDecimal("100.00"));

        BuyResult result = service.buy(buyer, id).join();

        assertThat(result.outcome()).isEqualTo(BuyOutcome.SUCCESS);
        assertThat(economy.balance(buyer)).isEqualByComparingTo("900.00");
        assertThat(economy.balance(seller)).isEqualByComparingTo("95.00");
        assertThat(listings.findById(id).join().orElseThrow().status()).isEqualTo(ListingStatus.SOLD);

        assertThat(mailbox.findByOwner(buyer).join()).hasSize(1);
        assertThat(mailbox.findByOwner(buyer).join().getFirst().itemData()).containsExactly(item);
    }

    @Test
    void buyWithInsufficientFundsRevertsListingAndChargesNobody() {
        UUID buyer = UUID.randomUUID();
        economy.seed(buyer, "10.00");
        UUID id = insertActive(new BigDecimal("100.00"));

        BuyResult result = service.buy(buyer, id).join();

        assertThat(result.outcome()).isEqualTo(BuyOutcome.INSUFFICIENT_FUNDS);
        assertThat(listings.findById(id).join().orElseThrow().status()).isEqualTo(ListingStatus.ACTIVE);
        assertThat(economy.balance(buyer)).isEqualByComparingTo("10.00");
        assertThat(economy.balance(seller)).isEqualByComparingTo("0");
        assertThat(mailbox.findByOwner(buyer).join()).isEmpty();
    }

    @Test
    void cannotBuyOwnListing() {
        UUID id = insertActive(new BigDecimal("100.00"));

        BuyResult result = service.buy(seller, id).join();

        assertThat(result.outcome()).isEqualTo(BuyOutcome.CANNOT_BUY_OWN);
        assertThat(listings.findById(id).join().orElseThrow().status()).isEqualTo(ListingStatus.ACTIVE);
    }

    @Test
    void buyingMissingListingReportsUnavailable() {
        assertThat(service.buy(UUID.randomUUID(), UUID.randomUUID()).join().outcome())
                .isEqualTo(BuyOutcome.NOT_AVAILABLE);
    }

    @Test
    void secondBuyerOfSoldListingIsRejected() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        economy.seed(first, "1000.00");
        economy.seed(second, "1000.00");
        UUID id = insertActive(new BigDecimal("100.00"));

        assertThat(service.buy(first, id).join().outcome()).isEqualTo(BuyOutcome.SUCCESS);
        assertThat(service.buy(second, id).join().outcome()).isEqualTo(BuyOutcome.NOT_AVAILABLE);
        assertThat(economy.balance(second)).isEqualByComparingTo("1000.00");
    }

    @Test
    void cancelReturnsItemToSeller() {
        UUID id = insertActive(new BigDecimal("100.00"));

        assertThat(service.cancelListing(id, seller).join()).isEqualTo(CancelOutcome.SUCCESS);
        assertThat(listings.findById(id).join().orElseThrow().status()).isEqualTo(ListingStatus.CANCELLED);
        assertThat(mailbox.findByOwner(seller).join()).hasSize(1);
    }

    @Test
    void resumeSaleFinishesAPaidButUndeliveredPurchase() {
        UUID buyer = UUID.randomUUID();
        UUID id = insertActive(new BigDecimal("100.00"));
        listings.claim(id, buyer).join();
        listings.markBuyerPaid(id).join();
        AuctionListing locked = listings.findById(id).join().orElseThrow();

        service.resumeSale(locked).join();

        assertThat(economy.balance(seller)).isEqualByComparingTo("95.00");
        assertThat(listings.findById(id).join().orElseThrow().status()).isEqualTo(ListingStatus.SOLD);
        assertThat(mailbox.findByOwner(buyer).join()).hasSize(1);
    }

    /** In-memory economy mirroring the real withdraw/deposit semantics. */
    private static final class FakeEconomy implements EconomyAPI {
        private final Map<UUID, BigDecimal> balances = new ConcurrentHashMap<>();

        void seed(UUID uuid, String amount) {
            balances.put(uuid, new BigDecimal(amount));
        }

        BigDecimal balance(UUID uuid) {
            return balances.getOrDefault(uuid, BigDecimal.ZERO);
        }

        @Override
        public CompletableFuture<BigDecimal> getBalance(UUID uuid) {
            return CompletableFuture.completedFuture(balance(uuid));
        }

        @Override
        public CompletableFuture<Boolean> has(UUID uuid, BigDecimal amount) {
            return CompletableFuture.completedFuture(balance(uuid).compareTo(amount) >= 0);
        }

        @Override
        public CompletableFuture<Void> deposit(UUID uuid, BigDecimal amount) {
            balances.merge(uuid, amount, BigDecimal::add);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Boolean> withdraw(UUID uuid, BigDecimal amount) {
            BigDecimal current = balance(uuid);
            if (current.compareTo(amount) < 0) {
                return CompletableFuture.completedFuture(false);
            }
            balances.put(uuid, current.subtract(amount));
            return CompletableFuture.completedFuture(true);
        }

        @Override
        public CompletableFuture<Void> set(UUID uuid, BigDecimal amount) {
            balances.put(uuid, amount);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Boolean> transfer(UUID from, UUID to, BigDecimal amount) {
            BigDecimal current = balance(from);
            if (current.compareTo(amount) < 0) {
                return CompletableFuture.completedFuture(false);
            }
            balances.put(from, current.subtract(amount));
            balances.merge(to, amount, BigDecimal::add);
            return CompletableFuture.completedFuture(true);
        }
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
