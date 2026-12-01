package net.sylphian.minecraft.npcs.config;

import org.jspecify.annotations.Nullable;

/**
 * One clickable choice in a dialogue node.
 *
 * @param label   the raw MiniMessage choice label
 * @param tooltip an optional raw MiniMessage hover tooltip, or null for none
 * @param width   button width in pixels, or 0 for the engine default
 * @param action  the action taken when clicked
 * @param showIf  a condition that must hold for the choice to be shown, or null for always
 */
public record DialogueChoice(
        String label, @Nullable String tooltip, int width, NpcAction action, @Nullable String showIf) {}
