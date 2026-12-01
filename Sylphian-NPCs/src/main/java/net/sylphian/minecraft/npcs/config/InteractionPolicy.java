package net.sylphian.minecraft.npcs.config;

import net.kyori.adventure.text.Component;
import org.jspecify.annotations.Nullable;

/**
 * Interaction gating for an NPC: an optional permission node and an optional
 * per-player cooldown, each with an optional denial message. Denial is silent
 * when the matching message is null.
 *
 * @param permission        the permission node required to interact, or null for none
 * @param permissionMessage the message shown to a player who lacks the permission, or null for silent
 * @param cooldownMillis    the per-player interaction cooldown in milliseconds, or {@code -1} to inherit the
 *                          global default
 * @param cooldownMessage   the message shown to a player still on cooldown, or null for silent
 */
public record InteractionPolicy(
        @Nullable String permission,
        @Nullable Component permissionMessage,
        long cooldownMillis,
        @Nullable Component cooldownMessage) {

    /** No permission and no explicit cooldown (inherits the global default). */
    public static final InteractionPolicy NONE = new InteractionPolicy(null, null, -1L, null);
}
