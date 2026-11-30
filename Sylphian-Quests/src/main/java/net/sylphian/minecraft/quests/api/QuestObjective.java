package net.sylphian.minecraft.quests.api;

import org.bukkit.entity.Player;

/**
 * A single objective within a quest.
 *
 * <p>Objectives are either <em>event-tracked</em> (progress accumulates from gameplay
 * events reported through {@link QuestAPI#reportProgress} and is stored per objective)
 * or <em>snapshot</em> (satisfaction is evaluated live at interaction time and nothing
 * is stored).</p>
 *
 * <p>{@code id()} is the stable storage key for an event-tracked objective's progress
 * row. It must not change once players have progress against it; reordering a quest's
 * objective list is always safe since progress is keyed by id, never by position.</p>
 *
 * <p>Implemented by the four built-in types and by content modules through
 * {@link ObjectiveType}. Instances are immutable value types.</p>
 */
public interface QuestObjective {

    /** @return the stable id used as this objective's progress storage key */
    String id();

    /** @return the YAML {@code type:} token this objective was parsed from, e.g. {@code "collect"} */
    String typeId();

    /** @return true when progress is accumulated by reported events and persisted per objective */
    boolean eventTracked();

    /** @return the value that marks the objective complete (1 for a binary objective) */
    int requiredCount();

    /**
     * Returns the player's current progress value, uncapped. Snapshot objectives read
     * it live from the player; event-tracked objectives return {@code stored}.
     *
     * @param player   the player
     * @param stored   the persisted progress value for this objective
     * @param services the soft-dep accessors available this session
     * @return the current progress value
     */
    int current(Player player, int stored, ObjectiveServices services);

    /**
     * Returns a short human label for progress lines, e.g. {@code "Collect Iron Ore"}.
     * Plain text; the renderer escapes it and appends the {@code (current/required)} count.
     *
     * @param player the player the objective is shown to
     * @return the label text
     */
    String label(Player player);

    /**
     * Advances this objective when an event token matches. Only consulted for
     * event-tracked objectives.
     *
     * @param token the reported event token, e.g. an entity key or item id
     * @return true if this objective should advance for the token
     */
    default boolean matches(String token) {
        return false;
    }

    /**
     * Hook run on the main thread when the owning quest is turned in, before the
     * completion is recorded. Used by collect objectives to consume the handed-in items.
     *
     * <p>The write can still fail, so a hook that consumes must return
     * {@link TurnInResult#consumed} with an undo, and one whose requirement has lapsed since
     * the satisfaction check must return {@link TurnInResult#refused} rather than consume a
     * partial amount.</p>
     *
     * @param player   the completing player
     * @param services the soft-dep accessors available this session
     * @return what the hook did, and how to undo it
     */
    default TurnInResult onTurnIn(Player player, ObjectiveServices services) {
        return TurnInResult.ok();
    }
}
