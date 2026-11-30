package net.sylphian.minecraft.quests.service;

import net.sylphian.minecraft.quests.config.FlagEffects;
import net.sylphian.minecraft.quests.db.models.PlayerQuestSnapshot;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A player's in-memory quest state: which quests are active (with per-objective
 * progress) and which are completed. A render/early-exit snapshot of the database,
 * seeded on join and kept current on accept, progress, and completion. All mutation
 * happens on the main thread; concurrent maps make publishing from the load thread safe.
 */
public final class PlayerQuestState {

    private final Map<String, Map<String, Integer>> activeProgress = new ConcurrentHashMap<>();
    private final Map<String, Long> startedAt = new ConcurrentHashMap<>();
    private final Map<String, Long> completedAt = new ConcurrentHashMap<>();
    private final Map<String, Integer> timesCompleted = new ConcurrentHashMap<>();
    private final Map<String, String> flags = new ConcurrentHashMap<>();

    /** Builds state from a freshly loaded snapshot. */
    public static PlayerQuestState from(PlayerQuestSnapshot snapshot) {
        PlayerQuestState state = new PlayerQuestState();
        for (String questId : snapshot.startedAt().keySet()) {
            state.activeProgress.computeIfAbsent(questId, k -> new ConcurrentHashMap<>());
        }
        state.startedAt.putAll(snapshot.startedAt());
        for (Map.Entry<String, Map<String, Integer>> entry : snapshot.progress().entrySet()) {
            state.activeProgress.computeIfAbsent(entry.getKey(), k -> new ConcurrentHashMap<>())
                    .putAll(entry.getValue());
        }
        state.completedAt.putAll(snapshot.completedAt());
        state.timesCompleted.putAll(snapshot.timesCompleted());
        state.flags.putAll(snapshot.flags());
        return state;
    }

    public boolean isActive(String questId) {
        return activeProgress.containsKey(questId);
    }

    public boolean isCompleted(String questId) {
        return completedAt.containsKey(questId);
    }

    /** @return epoch seconds the quest was accepted, or 0 if it isn't active */
    public long startedAt(String questId) {
        return startedAt.getOrDefault(questId, 0L);
    }

    public long completedAt(String questId) {
        return completedAt.getOrDefault(questId, 0L);
    }

    /** @return how many times the quest has been completed (0 if never) */
    public int timesCompleted(String questId) {
        return timesCompleted.getOrDefault(questId, 0);
    }

    public int progress(String questId, String objectiveId) {
        Map<String, Integer> map = activeProgress.get(questId);
        return map == null ? 0 : map.getOrDefault(objectiveId, 0);
    }

    public Set<String> activeQuests() {
        return activeProgress.keySet();
    }

    public void startActive(String questId) {
        activeProgress.computeIfAbsent(questId, k -> new ConcurrentHashMap<>());
        startedAt.put(questId, java.time.Instant.now().getEpochSecond());
    }

    public void setProgress(String questId, String objectiveId, int value) {
        activeProgress.computeIfAbsent(questId, k -> new ConcurrentHashMap<>()).put(objectiveId, value);
    }

    public void addProgress(String questId, String objectiveId, int delta) {
        activeProgress.computeIfAbsent(questId, k -> new ConcurrentHashMap<>())
                .merge(objectiveId, delta, Integer::sum);
    }

    public void complete(String questId, long when) {
        activeProgress.remove(questId);
        startedAt.remove(questId);
        completedAt.put(questId, when);
        timesCompleted.merge(questId, 1, Integer::sum);
    }

    public void clear(String questId) {
        activeProgress.remove(questId);
        startedAt.remove(questId);
        completedAt.remove(questId);
        timesCompleted.remove(questId);
    }

    /** Drops active progress for a quest, leaving its completion history and flags untouched. */
    public void abandon(String questId) {
        activeProgress.remove(questId);
        startedAt.remove(questId);
    }

    /** @return the flag's value, or null if unset */
    public @org.jspecify.annotations.Nullable String flag(String key) {
        return flags.get(key);
    }

    /** @return an immutable view of every flag currently set */
    public Map<String, String> flags() {
        return Map.copyOf(flags);
    }

    /** @return true if the flag is set and its value is not "false" */
    public boolean hasFlag(String key) {
        String value = flags.get(key);
        return value != null && !value.equalsIgnoreCase("false");
    }

    public void setFlag(String key, String value) {
        flags.put(key, value);
    }

    /** Removes a flag, so it satisfies no comparison at all. */
    public void clearFlag(String key) {
        flags.remove(key);
    }

    /**
     * Adds to a numeric flag, treating an absent or non-numeric value as zero.
     *
     * @param key   the flag key
     * @param delta the amount to add
     */
    public void addFlag(String key, long delta) {
        flags.merge(key, Long.toString(delta), (existing, ignored) -> {
            try {
                return Long.toString(Long.parseLong(existing.trim()) + delta);
            } catch (NumberFormatException e) {
                return Long.toString(delta);
            }
        });
    }

    /** Applies a batch of flag changes, mirroring what the repository writes. */
    public void apply(FlagEffects effects) {
        effects.set().forEach(this::setFlag);
        effects.clear().forEach(this::clearFlag);
        effects.add().forEach(this::addFlag);
    }
}
