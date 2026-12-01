package net.sylphian.minecraft.npcs.config;

import java.util.List;

/**
 * One page of a dialogue: body text and item icons followed by choices.
 *
 * @param id        the node id, unique within its dialogue
 * @param columns   button grid columns for this node (0 = inherit the dialogue default)
 * @param textWidth wrap width in pixels for the text lines (0 = engine default)
 * @param lines     the raw MiniMessage text lines shown when the node is rendered
 * @param items     item icons shown after the text lines
 * @param choices   the clickable choices, in display order
 */
public record DialogueNode(
        String id,
        int columns,
        int textWidth,
        List<String> lines,
        List<DialogueItemBody> items,
        List<DialogueChoice> choices) {}
