package net.sylphian.minecraft.npcs.config;

import org.jspecify.annotations.Nullable;

import java.util.Map;

/**
 * A dialogue: a set of nodes with a designated entry node.
 *
 * <p>Text fields hold raw MiniMessage; they are resolved for placeholders and
 * deserialized per-player at render time.</p>
 *
 * @param id              the dialogue id
 * @param title           the raw MiniMessage screen title, or null to fall back to a default
 * @param closeWithEscape whether the player may close the screen with ESC
 * @param columns         default button grid columns for its nodes (0 = 1 column)
 * @param exitLabel       raw MiniMessage label for a dedicated exit button, or null for none
 * @param entryNodeId     the node rendered when the dialogue opens
 * @param nodes           all nodes keyed by node id
 */
public record DialogueDefinition(
        String id,
        @Nullable String title,
        boolean closeWithEscape,
        int columns,
        @Nullable String exitLabel,
        String entryNodeId,
        Map<String, DialogueNode> nodes) {}
