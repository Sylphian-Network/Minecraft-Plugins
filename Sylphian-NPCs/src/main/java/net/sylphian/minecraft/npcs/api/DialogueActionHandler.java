package net.sylphian.minecraft.npcs.api;

import org.bukkit.entity.Player;

/**
 * Handles a dialogue choice action of the form {@code custom: <verb> <arg>}. Registered
 * on {@link NpcAPI} under a verb (e.g. {@code set-flag}, {@code start-quest}) so other
 * modules can act on a dialogue click without Sylphian-NPCs depending on them. Invoked
 * on the main thread.
 */
@FunctionalInterface
public interface DialogueActionHandler {

    /**
     * @param player the clicking player
     * @param arg    the argument after the verb (may be empty)
     */
    void run(Player player, String arg);
}
