package net.sylphian.minecraft.quests.api;

import org.jspecify.annotations.Nullable;

/**
 * Static access point to the Quest API.
 */
public final class QuestProvider {

    private static @Nullable QuestAPI api;

    private QuestProvider() {
    }

    /**
     * Registers the active implementation. Called once by Sylphian-Quests on enable.
     *
     * @param impl the implementation to expose
     */
    public static void register(QuestAPI impl) {
        api = impl;
    }

    /** Clears the registered implementation. Called by Sylphian-Quests on disable. */
    public static void unregister() {
        api = null;
    }

    /** @return true if a Quest implementation is currently registered */
    public static boolean isAvailable() {
        return api != null;
    }

    /**
     * Returns the active implementation.
     *
     * @return the registered {@link QuestAPI}
     * @throws IllegalStateException if Sylphian-Quests is not loaded
     */
    public static QuestAPI get() {
        if (api == null) {
            throw new IllegalStateException(
                    "Sylphian-Quests is not loaded; guard with QuestProvider.isAvailable() if it is optional.");
        }
        return api;
    }
}
