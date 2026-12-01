package net.sylphian.minecraft.auction.db.dao;

import org.jdbi.v3.sqlobject.config.RegisterConstructorMapper;
import org.jdbi.v3.sqlobject.customizer.Bind;
import org.jdbi.v3.sqlobject.statement.SqlQuery;
import org.jdbi.v3.sqlobject.statement.SqlUpdate;

import java.util.List;
import java.util.Optional;

/**
 * Data Access Object for the sylphian_auction_mailbox table.
 *
 * <p>{@code insert} is idempotent on {@code (source_listing, reason)} so a delivery replayed by
 * recovery never duplicates an item; {@code delete} is an atomic claim so two servers cannot both
 * hand the same item to a player.</p>
 */
@RegisterConstructorMapper(AuctionMailboxDao.MailRow.class)
public interface AuctionMailboxDao {

    /** Inserts a delivery, ignoring a duplicate (source_listing, reason). */
    @SqlUpdate("""
            INSERT IGNORE INTO sylphian_auction_mailbox (mail_id, owner_uuid, item_data, reason, source_listing, created_at)
            VALUES (:id, :owner, :itemData, :reason, :source, :now)
            """)
    void insert(@Bind("id") String id, @Bind("owner") String owner, @Bind("itemData") byte[] itemData,
                @Bind("reason") String reason, @Bind("source") String source, @Bind("now") long now);

    /** Finds a single delivery by id. */
    @SqlQuery("SELECT * FROM sylphian_auction_mailbox WHERE mail_id = :id")
    Optional<MailRow> findById(@Bind("id") String id);

    /** Returns all pending deliveries for a player, oldest first. */
    @SqlQuery("SELECT * FROM sylphian_auction_mailbox WHERE owner_uuid = :owner ORDER BY created_at ASC")
    List<MailRow> findByOwner(@Bind("owner") String owner);

    /** Atomically removes a delivery owned by a player. Returns 1 if this caller claimed it. */
    @SqlUpdate("DELETE FROM sylphian_auction_mailbox WHERE mail_id = :id AND owner_uuid = :owner")
    int delete(@Bind("id") String id, @Bind("owner") String owner);

    /** Raw row from the sylphian_auction_mailbox table. */
    record MailRow(String mailId, String ownerUuid, byte[] itemData, String reason, String sourceListing, long createdAt) {
    }
}
