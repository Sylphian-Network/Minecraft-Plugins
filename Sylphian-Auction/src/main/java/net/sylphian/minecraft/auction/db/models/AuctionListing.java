package net.sylphian.minecraft.auction.db.models;

import net.sylphian.minecraft.auction.model.ListingStatus;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Domain model for a single auction listing. Carries the item as raw serialized bytes so the
 * persistence layer stays free of the Bukkit runtime; convert with
 * {@code net.sylphian.minecraft.auction.service.ItemCodec} at the service/GUI boundary.
 *
 * @param listingId    globally unique listing id
 * @param sellerUuid   the seller
 * @param sellerName   the seller's name, cached at list time for cross-server display
 * @param itemData     the full item stack, serialized via Paper's byte format
 * @param itemMaterial the item's material name, for filtering without deserialising
 * @param itemDisplay  the item's plain-text display name, for listing rows
 * @param quantity     the stack amount
 * @param price        the total buy-now price
 * @param status       the current lifecycle state
 * @param buyerUuid    the claiming buyer, or {@code null} while ACTIVE
 * @param buyerPaid    saga marker: the buyer has been debited
 * @param sellerPaid   saga marker: the seller has been credited
 * @param lockedAt     epoch seconds the listing was locked, or {@code null} while ACTIVE
 * @param createdAt    epoch seconds the listing was created
 * @param expiresAt    epoch seconds the listing expires
 */
public record AuctionListing(UUID listingId, UUID sellerUuid, String sellerName, byte[] itemData,
                             String itemMaterial, String itemDisplay, int quantity, BigDecimal price,
                             ListingStatus status, @Nullable UUID buyerUuid, boolean buyerPaid,
                             boolean sellerPaid, @Nullable Long lockedAt, long createdAt, long expiresAt) {
}
