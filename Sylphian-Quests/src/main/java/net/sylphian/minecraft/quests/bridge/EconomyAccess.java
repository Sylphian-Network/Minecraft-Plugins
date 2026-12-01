package net.sylphian.minecraft.quests.bridge;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Deposits currency via Sylphian-Economy. Absent when that plugin is not installed. */
public interface EconomyAccess {

    /**
     * Adds currency to a player.
     *
     * @param player the player's UUID
     * @param amount a positive amount
     * @return a future that completes once the deposit has been recorded
     */
    CompletableFuture<Void> deposit(UUID player, BigDecimal amount);
}
