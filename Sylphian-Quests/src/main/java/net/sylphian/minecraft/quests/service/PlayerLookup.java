package net.sylphian.minecraft.quests.service;

import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

/** Resolves an online player by uuid. */
@FunctionalInterface
public interface PlayerLookup {

    /**
     * @param uuid the player uuid
     * @return the online player, or null if they are not on this server
     */
    @Nullable Player find(UUID uuid);
}
