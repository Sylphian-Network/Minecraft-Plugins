package net.sylphian.minecraft.quests.config;

import org.jspecify.annotations.Nullable;

/**
 * An edge from a questline step to a successor, optionally gated by a condition.
 *
 * @param to        the successor quest id
 * @param condition a condition expression that must hold for this edge to open, or
 *                  null for an unconditional edge. Forms: {@code flag:key},
 *                  {@code flag:key=value}, {@code quest-complete:id}, {@code quest-active:id}
 */
public record StepBranch(String to, @Nullable String condition) {
}
