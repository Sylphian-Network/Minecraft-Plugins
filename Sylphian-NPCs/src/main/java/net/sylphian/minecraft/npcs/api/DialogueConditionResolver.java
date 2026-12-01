package net.sylphian.minecraft.npcs.api;

import org.bukkit.entity.Player;

/**
 * Decides whether a dialogue choice with a {@code show-if} of the registered prefix
 * is visible to a player. Registered on {@link NpcAPI} under a prefix (e.g.
 * {@code flag}, {@code quest-complete}) so other modules can gate dialogue on their
 * own state without Sylphian-NPCs depending on them.
 */
@FunctionalInterface
public interface DialogueConditionResolver {

    /**
     * @param player the viewing player
     * @param arg    the part of the {@code show-if} after the prefix (may be empty)
     * @return true if the choice should be shown
     */
    boolean test(Player player, String arg);
}
