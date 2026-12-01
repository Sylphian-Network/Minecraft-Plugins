package net.sylphian.minecraft.auction.db.dao;

import org.jdbi.v3.sqlobject.config.RegisterConstructorMapper;
import org.jdbi.v3.sqlobject.customizer.Bind;
import org.jdbi.v3.sqlobject.customizer.Define;
import org.jdbi.v3.sqlobject.statement.SqlQuery;
import org.jdbi.v3.sqlobject.statement.SqlUpdate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * Data Access Object for the sylphian_auction_listings table.
 *
 * <p>The state-changing methods are single-row conditional updates whose affected-row count acts as
 * the cross-server lock: {@code claim} and {@code markSold} succeed for exactly one caller.</p>
 */
@RegisterConstructorMapper(AuctionListingDao.ListingRow.class)
public interface AuctionListingDao {

    /** Finds a single listing by id. */
    @SqlQuery("SELECT * FROM sylphian_auction_listings WHERE listing_id = :id")
    Optional<ListingRow> findById(@Bind("id") String id);

    /** Returns a page of buyable listings in the requested order. */
    @SqlQuery("SELECT * FROM sylphian_auction_listings WHERE status = 'ACTIVE' AND expires_at > :now ORDER BY <orderBy> LIMIT :limit OFFSET :offset")
    List<ListingRow> findActive(@Define("orderBy") String orderBy, @Bind("now") long now,
                                @Bind("limit") int limit, @Bind("offset") int offset);

    /** Counts buyable listings, for pagination. */
    @SqlQuery("SELECT COUNT(*) FROM sylphian_auction_listings WHERE status = 'ACTIVE' AND expires_at > :now")
    int countActive(@Bind("now") long now);

    /** Returns a seller's live listings, newest first. */
    @SqlQuery("SELECT * FROM sylphian_auction_listings WHERE seller_uuid = :seller AND status IN ('ACTIVE', 'LOCKED') ORDER BY created_at DESC")
    List<ListingRow> findBySeller(@Bind("seller") String seller);

    /** Counts a seller's live listings, for the per-player cap. */
    @SqlQuery("SELECT COUNT(*) FROM sylphian_auction_listings WHERE seller_uuid = :seller AND status IN ('ACTIVE', 'LOCKED')")
    int countBySeller(@Bind("seller") String seller);

    /** Returns active listings whose expiry has passed, for the maintenance sweep. */
    @SqlQuery("SELECT * FROM sylphian_auction_listings WHERE status = 'ACTIVE' AND expires_at <= :now LIMIT :limit")
    List<ListingRow> findExpired(@Bind("now") long now, @Bind("limit") int limit);

    /** Returns listings stuck mid-sale past the grace period, for recovery. */
    @SqlQuery("SELECT * FROM sylphian_auction_listings WHERE status = 'LOCKED' AND locked_at <= :cutoff LIMIT :limit")
    List<ListingRow> findStaleLocked(@Bind("cutoff") long cutoff, @Bind("limit") int limit);

    /** Inserts a new active listing. */
    @SqlUpdate("""
            INSERT INTO sylphian_auction_listings
                (listing_id, seller_uuid, seller_name, item_data, item_material, item_display,
                 quantity, price, status, buyer_paid, seller_paid, created_at, expires_at)
            VALUES
                (:id, :seller, :sellerName, :itemData, :material, :display,
                 :quantity, :price, 'ACTIVE', FALSE, FALSE, :now, :expiresAt)
            """)
    void insert(@Bind("id") String id, @Bind("seller") String seller, @Bind("sellerName") String sellerName,
                @Bind("itemData") byte[] itemData, @Bind("material") String material, @Bind("display") String display,
                @Bind("quantity") int quantity, @Bind("price") BigDecimal price,
                @Bind("now") long now, @Bind("expiresAt") long expiresAt);

    /** Atomically claims an active, unexpired listing for a buyer. Returns 1 on success, 0 otherwise. */
    @SqlUpdate("UPDATE sylphian_auction_listings SET status = 'LOCKED', buyer_uuid = :buyer, locked_at = :now WHERE listing_id = :id AND status = 'ACTIVE' AND expires_at > :now")
    int claim(@Bind("id") String id, @Bind("buyer") String buyer, @Bind("now") long now);

    /** Marks the buyer as debited. */
    @SqlUpdate("UPDATE sylphian_auction_listings SET buyer_paid = TRUE WHERE listing_id = :id")
    void markBuyerPaid(@Bind("id") String id);

    /** Marks the seller as credited. */
    @SqlUpdate("UPDATE sylphian_auction_listings SET seller_paid = TRUE WHERE listing_id = :id")
    void markSellerPaid(@Bind("id") String id);

    /** Reverts a locked listing to active (compensation when a buyer cannot pay). Returns rows affected. */
    @SqlUpdate("UPDATE sylphian_auction_listings SET status = 'ACTIVE', buyer_uuid = NULL, locked_at = NULL WHERE listing_id = :id AND status = 'LOCKED'")
    int unlock(@Bind("id") String id);

    /** Finalises a locked listing as sold. Returns rows affected. */
    @SqlUpdate("UPDATE sylphian_auction_listings SET status = 'SOLD' WHERE listing_id = :id AND status = 'LOCKED'")
    int markSold(@Bind("id") String id);

    /** Marks an active listing expired. Returns 1 for the caller that wins the transition. */
    @SqlUpdate("UPDATE sylphian_auction_listings SET status = 'EXPIRED' WHERE listing_id = :id AND status = 'ACTIVE'")
    int markExpired(@Bind("id") String id);

    /** Refreshes a locked listing's timestamp to claim it for recovery. Returns rows affected. */
    @SqlUpdate("UPDATE sylphian_auction_listings SET locked_at = :now WHERE listing_id = :id AND status = 'LOCKED'")
    int bumpLock(@Bind("id") String id, @Bind("now") long now);

    /** Cancels a seller's own active listing. Returns 1 for the caller that wins the transition. */
    @SqlUpdate("UPDATE sylphian_auction_listings SET status = 'CANCELLED' WHERE listing_id = :id AND seller_uuid = :seller AND status = 'ACTIVE'")
    int cancel(@Bind("id") String id, @Bind("seller") String seller);

    /** Cancels any active listing (administrative). Returns 1 for the caller that wins the transition. */
    @SqlUpdate("UPDATE sylphian_auction_listings SET status = 'CANCELLED' WHERE listing_id = :id AND status = 'ACTIVE'")
    int cancelActive(@Bind("id") String id);

    /** Raw row from the sylphian_auction_listings table. */
    record ListingRow(String listingId, String sellerUuid, String sellerName, byte[] itemData,
                      String itemMaterial, String itemDisplay, int quantity, BigDecimal price,
                      String status, String buyerUuid, boolean buyerPaid, boolean sellerPaid,
                      Long lockedAt, long createdAt, long expiresAt) {
    }
}
