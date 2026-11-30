package net.sylphian.minecraft.quests.api;

import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

/**
 * The outcome of {@link QuestObjective#onTurnIn}.
 *
 * <p>The hook runs before the completion is recorded, so an objective that consumes
 * something returns {@link #consumed} with a rollback the engine runs if the write then
 * fails, and {@link #refused} if what it needs is no longer there.</p>
 */
public sealed interface TurnInResult {

    /** @return a result for a hook that consumed nothing */
    static TurnInResult ok() {
        return Applied.NOTHING;
    }

    /**
     * @param rollback restores what the hook consumed, run on the main thread if the
     *                 completion write fails
     * @return a result carrying the undo for a hook that consumed something
     */
    static TurnInResult consumed(Consumer<Player> rollback) {
        return new Applied(rollback);
    }

    /**
     * @param reason plain text shown to the player, e.g. "You no longer have Iron Ore"
     * @return a result that abandons the turn-in, leaving the quest active
     */
    static TurnInResult refused(String reason) {
        return new Refused(reason);
    }

    /** The hook ran; {@code rollback} undoes it, or is null if it consumed nothing. */
    record Applied(@Nullable Consumer<Player> rollback) implements TurnInResult {
        static final Applied NOTHING = new Applied(null);
    }

    /** The hook could not run, and the turn-in is abandoned. */
    record Refused(String reason) implements TurnInResult {}
}
