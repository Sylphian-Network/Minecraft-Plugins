package net.sylphian.minecraft.auction.model;

/**
 * Ordering options for the browse GUI. Each maps to a fixed, injection-safe SQL {@code ORDER BY}
 * clause supplied to the DAO.
 */
public enum BrowseSort {
    NEWEST("created_at DESC"),
    PRICE_LOW("price ASC, created_at DESC"),
    PRICE_HIGH("price DESC, created_at DESC");

    private final String orderClause;

    BrowseSort(String orderClause) {
        this.orderClause = orderClause;
    }

    /** @return the SQL ORDER BY body for this sort (no user input, safe to inline) */
    public String orderClause() {
        return orderClause;
    }

    /** @return the next sort in the cycle, for a toggle button */
    public BrowseSort next() {
        BrowseSort[] values = values();
        return values[(ordinal() + 1) % values.length];
    }
}
