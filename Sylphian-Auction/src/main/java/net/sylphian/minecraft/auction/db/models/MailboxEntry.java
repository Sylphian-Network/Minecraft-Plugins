package net.sylphian.minecraft.auction.db.models;

import net.sylphian.minecraft.auction.model.MailReason;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

/**
 * A pending delivery in a player's collection box.
 *
 * @param mailId        unique delivery id
 * @param ownerUuid     the recipient
 * @param itemData      the item to deliver, serialized via Paper's byte format
 * @param reason        why the item is waiting
 * @param sourceListing the listing this delivery originated from, or {@code null}
 * @param createdAt     epoch seconds the delivery was created
 */
public record MailboxEntry(UUID mailId, UUID ownerUuid, byte[] itemData, MailReason reason,
                           @Nullable UUID sourceListing, long createdAt) {
}
