package net.sylphian.minecraft.npcs.config;

import org.bukkit.Material;
import org.jspecify.annotations.Nullable;

/**
 * An item icon shown in a dialogue node's body.
 *
 * @param material        the vanilla item to display
 * @param text            an optional raw MiniMessage caption shown beside the icon
 * @param showTooltip     whether hovering the icon shows the vanilla item tooltip
 * @param showDecorations whether the icon shows its count and enchant glint
 * @param width           icon width in pixels, or 0 for the engine default
 * @param height          icon height in pixels, or 0 for the engine default
 */
public record DialogueItemBody(
        Material material,
        @Nullable String text,
        boolean showTooltip,
        boolean showDecorations,
        int width,
        int height) {}
