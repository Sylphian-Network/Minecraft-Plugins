package net.sylphian.minecraft.npcs.placeholder;

import org.bukkit.entity.Player;

/**
 * Resolves PlaceholderAPI placeholders inside a raw string for a player.
 * Only instantiated when PlaceholderAPI is present.
 */
public interface PlaceholderResolver {
    /**
     * @param player the player to resolve for
     * @param raw    the raw string, which may contain placeholders like {@code "%sylphian-economy_balance%"}
     * @return the string with placeholders resolved, or the original string if none apply
     */
    String resolve(Player player, String raw);
}
