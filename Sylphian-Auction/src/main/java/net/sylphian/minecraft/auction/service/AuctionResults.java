package net.sylphian.minecraft.auction.service;

import net.sylphian.minecraft.auction.db.models.AuctionListing;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;

/** Outcome types returned by {@link AuctionService} operations. */
public final class AuctionResults {

    private AuctionResults() {
    }

    /** Outcome of a purchase attempt. */
    public enum BuyOutcome {
        SUCCESS,
        NOT_AVAILABLE,
        CANNOT_BUY_OWN,
        INSUFFICIENT_FUNDS
    }

    /**
     * Result of a purchase attempt.
     *
     * @param outcome the outcome
     * @param listing the listing involved, when known (for messaging); may be {@code null}
     */
    public record BuyResult(BuyOutcome outcome, @Nullable AuctionListing listing) {
        public static BuyResult of(BuyOutcome outcome) {
            return new BuyResult(outcome, null);
        }
    }

    /** Outcome of a listing attempt. */
    public enum ListOutcome {
        SUCCESS,
        TOO_MANY,
        NO_ITEM,
        CANT_AFFORD_FEE,
        ERROR
    }

    /**
     * Result of a listing attempt.
     *
     * @param outcome  the outcome
     * @param fee      the fee charged on success; may be {@code null}
     * @param itemName the listed item's display name on success; may be {@code null}
     */
    public record ListResult(ListOutcome outcome, @Nullable BigDecimal fee, @Nullable String itemName) {
        public static ListResult of(ListOutcome outcome) {
            return new ListResult(outcome, null, null);
        }
    }

    /** Outcome of a cancel or administrative removal. */
    public enum CancelOutcome {
        SUCCESS,
        NOT_FOUND,
        NOT_OWNER,
        NOT_CANCELLABLE
    }

    /** Outcome of collecting an item from the mailbox. */
    public enum CollectOutcome {
        SUCCESS,
        NOT_FOUND,
        INVENTORY_FULL,
        CORRUPT
    }
}
