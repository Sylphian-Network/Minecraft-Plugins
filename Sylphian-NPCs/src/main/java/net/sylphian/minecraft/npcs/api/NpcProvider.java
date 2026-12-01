package net.sylphian.minecraft.npcs.api;

import org.jspecify.annotations.Nullable;

/**
 * Static access point to the NPC API.
 */
public final class NpcProvider {

    private static @Nullable NpcAPI api;

    private NpcProvider() {
    }

    /**
     * Registers the active NPC implementation. Called once by Sylphian-NPCs.
     *
     * @param impl the implementation to expose network-wide
     */
    public static void register(NpcAPI impl) {
        api = impl;
    }

    /**
     * Clears the registered implementation. Called by Sylphian-NPCs on disable.
     */
    public static void unregister() {
        api = null;
    }

    /**
     * @return {@code true} if an NPC implementation is currently registered
     */
    public static boolean isAvailable() {
        return api != null;
    }

    /**
     * Returns the active NPC implementation.
     *
     * @return the registered {@link NpcAPI}
     * @throws IllegalStateException if Sylphian-NPCs is not loaded
     */
    public static NpcAPI get() {
        if (api == null) {
            throw new IllegalStateException(
                    "Sylphian-NPCs is not loaded; guard with NpcProvider.isAvailable() if it is optional.");
        }
        return api;
    }
}
