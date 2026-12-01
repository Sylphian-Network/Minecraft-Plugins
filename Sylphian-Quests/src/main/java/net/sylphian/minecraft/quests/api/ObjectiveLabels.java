package net.sylphian.minecraft.quests.api;

import java.util.Locale;

/** Shared helpers for turning ids into the short, human labels objectives show on progress lines. */
public final class ObjectiveLabels {

    private ObjectiveLabels() {
    }

    /**
     * Turns a namespaced item id into a friendly tail, e.g.
     * {@code "sylphian-mining:iron_ore_chunk"} to {@code "iron ore chunk"}.
     *
     * @param namespacedId the item reference
     * @return the friendly short name
     */
    public static String shortItemName(String namespacedId) {
        int colon = namespacedId.indexOf(':');
        String tail = colon < 0 ? namespacedId : namespacedId.substring(colon + 1);
        int slash = tail.lastIndexOf('/');
        return friendly(slash < 0 ? tail : tail.substring(slash + 1));
    }

    /**
     * Lowercases and replaces underscores with spaces, e.g. {@code "IRON_GOLEM"} to
     * {@code "iron golem"}.
     *
     * @param raw the raw token
     * @return the friendly form
     */
    public static String friendly(String raw) {
        return raw.toLowerCase(Locale.ROOT).replace('_', ' ');
    }
}
