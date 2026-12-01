package net.sylphian.minecraft.npcs.api;

import org.bukkit.entity.Player;

/** A handler another module registers to react when a specific NPC is right-clicked. */
@FunctionalInterface
public interface NpcInteractionHandler {

    /**
     * Handles an interaction with the NPC. Called on the main thread.
     *
     * @param player the interacting player
     * @param npcId  the NPC id that was clicked
     * @return true if this handler consumed the interaction, suppressing the NPC's config actions
     */
    boolean handle(Player player, String npcId);
}
