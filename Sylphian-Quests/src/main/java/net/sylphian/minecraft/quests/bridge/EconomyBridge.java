package net.sylphian.minecraft.quests.bridge;

import net.sylphian.minecraft.economy.api.EconomyProvider;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * {@link EconomyAccess} backed by Sylphian-Economy. Only instantiate behind a runtime
 * presence check for Sylphian-Economy.
 */
public final class EconomyBridge implements EconomyAccess {

    @Override
    public CompletableFuture<Void> deposit(UUID player, BigDecimal amount) {
        return EconomyProvider.get().deposit(player, amount);
    }
}
