package net.sylphian.minecraft.auction.db.api;

import net.sylphian.minecraft.auction.db.models.MailboxEntry;
import net.sylphian.minecraft.auction.model.MailReason;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Async persistence for the collection box (mailbox). */
public interface IAuctionMailboxRepository {

    /**
     * Adds a delivery. Idempotent on {@code (sourceListing, reason)}: replaying a delivery from
     * recovery never duplicates the item.
     *
     * @param owner         the recipient
     * @param itemData      the serialized item
     * @param reason        why the item is waiting
     * @param sourceListing the originating listing, or {@code null}
     */
    CompletableFuture<Void> insert(UUID owner, byte[] itemData, MailReason reason, @Nullable UUID sourceListing);

    /** Returns all pending deliveries for a player, oldest first. */
    CompletableFuture<List<MailboxEntry>> findByOwner(UUID owner);

    /** Finds a delivery by id. */
    CompletableFuture<Optional<MailboxEntry>> findById(UUID mailId);

    /** Atomically removes a delivery owned by a player; {@code true} if this caller claimed it. */
    CompletableFuture<Boolean> delete(UUID mailId, UUID owner);
}
