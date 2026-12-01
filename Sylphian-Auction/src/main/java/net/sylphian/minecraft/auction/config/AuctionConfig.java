package net.sylphian.minecraft.auction.config;

import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Logger;

/**
 * Immutable snapshot of reloadable auction settings from config.yml.
 *
 * @param listingFeePercent    percentage of the price charged to list an item
 * @param listingFeeMin        floor for the listing fee
 * @param listingFeeMax        cap for the listing fee
 * @param salesTaxPercent      percentage of a sale price burned on completion
 * @param minPrice             inclusive minimum listing price
 * @param maxPrice             inclusive maximum listing price
 * @param defaultDuration      listing lifetime in seconds when none is given
 * @param maxDuration          hard cap on listing lifetime in seconds
 * @param allowedDurations     selectable listing lifetimes in seconds
 * @param maxActiveListings    live listings a single player may hold
 * @param maintenanceInterval  seconds between expiry/recovery sweeps
 * @param lockGraceSeconds     seconds a mid-sale listing may stay locked before recovery
 * @param blacklistedMaterials materials that may never be listed
 */
public record AuctionConfig(BigDecimal listingFeePercent, BigDecimal listingFeeMin, BigDecimal listingFeeMax,
                            BigDecimal salesTaxPercent, BigDecimal minPrice, BigDecimal maxPrice,
                            long defaultDuration, long maxDuration, List<Long> allowedDurations,
                            int maxActiveListings, long maintenanceInterval, long lockGraceSeconds,
                            Set<Material> blacklistedMaterials) {

    /** Builds a config snapshot from disk, skipping and logging unknown material names. */
    public static AuctionConfig from(FileConfiguration cfg, Logger log) {
        Set<Material> blacklist = EnumSet.noneOf(Material.class);
        for (String raw : cfg.getStringList("blacklisted-materials")) {
            Material material = Material.matchMaterial(raw);
            if (material == null) {
                log.warning("Unknown blacklisted material '" + raw + "', skipping.");
            } else {
                blacklist.add(material);
            }
        }

        List<Long> durations = cfg.getLongList("allowed-durations");
        if (durations.isEmpty()) {
            durations = List.of(86400L);
        }

        return new AuctionConfig(
                bd(cfg.getDouble("listing-fee-percent", 2.0)),
                bd(cfg.getDouble("listing-fee-min", 10.0)),
                bd(cfg.getDouble("listing-fee-max", 5000.0)),
                bd(cfg.getDouble("sales-tax-percent", 5.0)),
                bd(cfg.getDouble("min-price", 1.0)),
                bd(cfg.getDouble("max-price", 100_000_000.0)),
                cfg.getLong("default-duration-seconds", 172800),
                cfg.getLong("max-duration-seconds", 604800),
                List.copyOf(durations),
                cfg.getInt("max-active-listings-per-player", 24),
                cfg.getLong("maintenance-interval-seconds", 30),
                cfg.getLong("lock-grace-seconds", 120),
                blacklist);
    }

    /**
     * Computes the listing fee for a price, clamped to the configured min/max.
     *
     * @param price the asking price
     * @return the fee to charge (two decimal places)
     */
    public BigDecimal listingFee(BigDecimal price) {
        BigDecimal fee = price.multiply(listingFeePercent).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        if (fee.compareTo(listingFeeMin) < 0) fee = listingFeeMin;
        if (fee.compareTo(listingFeeMax) > 0) fee = listingFeeMax;
        return fee.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Computes the seller's proceeds for a sale after sales tax.
     *
     * @param price the sale price
     * @return the amount the seller receives (two decimal places, never negative)
     */
    public BigDecimal sellerProceeds(BigDecimal price) {
        BigDecimal tax = price.multiply(salesTaxPercent).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal net = price.subtract(tax);
        return net.signum() < 0 ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP) : net.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Resolves a requested duration to an allowed value, or the default when unset.
     *
     * @param requested the requested duration in seconds, or {@code null} for the default
     * @return the accepted duration, or {@code null} if the request is not permitted
     */
    public Long resolveDuration(Long requested) {
        if (requested == null) return defaultDuration;
        if (requested > maxDuration) return null;
        return allowedDurations.contains(requested) ? requested : null;
    }

    private static BigDecimal bd(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP);
    }
}
