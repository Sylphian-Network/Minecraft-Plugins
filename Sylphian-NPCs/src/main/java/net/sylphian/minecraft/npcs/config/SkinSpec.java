package net.sylphian.minecraft.npcs.config;

import org.jspecify.annotations.Nullable;

/**
 * A player-model NPC's skin source: either a direct {@code texture}+{@code signature}
 * pair, or a {@code playerName} to resolve asynchronously from Mojang.
 *
 * @param texture    the base64 texture value, or null when resolving by name
 * @param signature  the texture signature, or null
 * @param playerName the player name to fetch a skin for, or null when given directly
 */
public record SkinSpec(@Nullable String texture, @Nullable String signature, @Nullable String playerName) {

    /** @return true if the texture is supplied directly and needs no lookup */
    public boolean isDirect() {
        return texture != null && !texture.isBlank();
    }
}
