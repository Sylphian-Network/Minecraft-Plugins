package net.sylphian.minecraft.quests.db.models;

import java.util.Map;

/**
 * A player's persisted quest state, loaded in one batch for caching.
 *
 * @param startedAt       active quest id to its accepted timestamp (epoch seconds)
 * @param progress        quest id to a map of objective id to stored progress
 * @param completedAt     completed quest id to its last completion timestamp (epoch seconds)
 * @param timesCompleted  completed quest id to its total completion count
 * @param flags           story flag key to its value
 */
public record PlayerQuestSnapshot(
        Map<String, Long> startedAt,
        Map<String, Map<String, Integer>> progress,
        Map<String, Long> completedAt,
        Map<String, Integer> timesCompleted,
        Map<String, String> flags) {}
