package net.sylphian.minecraft.auction.model;

/**
 * Lifecycle state of an auction listing, stored as a string in the listings table.
 *
 * <p>{@code ACTIVE} listings are buyable. {@code LOCKED} marks a purchase in progress (the saga's
 * critical section). {@code SOLD}, {@code EXPIRED}, and {@code CANCELLED} are terminal.</p>
 */
public enum ListingStatus {
    ACTIVE,
    LOCKED,
    SOLD,
    EXPIRED,
    CANCELLED
}
