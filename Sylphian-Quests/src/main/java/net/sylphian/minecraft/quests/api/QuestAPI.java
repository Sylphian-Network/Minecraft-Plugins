package net.sylphian.minecraft.quests.api;

import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/**
 * The behaviour Sylphian-Quests exposes to content modules. Register objective kinds
 * through {@link QuestObjectiveRegistry}; report the gameplay events that advance them
 * through here. Obtain the live implementation via {@link QuestProvider}.
 */
public interface QuestAPI {

    /**
     * Advances every event-tracked objective on the player's active quests whose type
     * matches {@code typeId} and that {@link QuestObjective#matches accepts} {@code token},
     * capped at each objective's required count. Must be called on the main thread.
     *
     * @param player the player who triggered the event
     * @param typeId the objective type token, e.g. {@code "kill"} or {@code "gather"}
     * @param token  the event token matched against objectives, e.g. an entity key or item id
     * @param amount the amount to advance by (a single event is usually 1)
     */
    void reportProgress(Player player, String typeId, String token, int amount);

    /**
     * Sets a story flag, updating the cache and persisting asynchronously.
     *
     * @param player the player
     * @param key    the flag key
     * @param value  the value to store
     */
    void setFlag(Player player, String key, String value);

    /**
     * Removes a story flag.
     *
     * <p>Clearing is not the same as setting {@code "false"}: a cleared flag satisfies no
     * comparison at all, while {@code "false"} still matches {@code flag:key=false}.</p>
     *
     * @param player the player
     * @param key    the flag key
     */
    void clearFlag(Player player, String key);

    /**
     * Reads a story flag from the player's cached state.
     *
     * @param player the player
     * @param key    the flag key
     * @return the value, or null if unset or their state is not loaded
     */
    @Nullable String flag(Player player, String key);

    /**
     * Evaluates a condition expression against the player's cached state.
     *
     * @param player    the player
     * @param condition the expression, in the shared condition grammar
     * @return true if it holds; false if it does not, is malformed, or their state is not loaded
     */
    boolean conditionHolds(Player player, String condition);
}
