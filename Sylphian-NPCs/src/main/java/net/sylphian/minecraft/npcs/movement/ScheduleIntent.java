package net.sylphian.minecraft.npcs.movement;

import net.sylphian.minecraft.npcs.config.ScheduleSegment;
import org.jspecify.annotations.Nullable;

/**
 * What a scheduled NPC should do this tick, decided purely from its active segment and current
 * phase. Holds no Bukkit or packet state, so the transition rules are unit-testable on their own;
 * {@link ScheduledMover} is the thin layer that applies an intent to an entity.
 */
sealed interface ScheduleIntent {

    /** Start walking the segment's wander loop. */
    record Wander(ScheduleSegment segment) implements ScheduleIntent {}

    /** Start walking to the segment's anchor. */
    record Transit(ScheduleSegment segment) implements ScheduleIntent {}

    /** Take up the segment's anchor and rest pose now, without walking there. */
    record Settle(ScheduleSegment segment) implements ScheduleIntent {}

    /** Drop to idle: no segment is active, so the NPC stands and takes no interaction. */
    record Idle() implements ScheduleIntent {}

    /** Keep walking the current route. */
    record Advance(ScheduleSegment segment) implements ScheduleIntent {}

    /** Nothing to do. */
    record Hold() implements ScheduleIntent {}

    /**
     * Decides this tick's intent.
     *
     * <p>A segment change picks how to enter the new segment. Within a segment, an NPC nobody can
     * see never walks: a transit settles at its anchor immediately, since that is where a player
     * arriving later expects to find it, and a wander holds its place on the loop.</p>
     *
     * @param active           the segment active right now, or null if none is
     * @param currentSegmentId the segment the NPC is already in, or null if none
     * @param phase            what the NPC is doing now
     * @param viewed           whether any player is currently shown this NPC
     * @param atAnchor         whether the NPC already stands on {@code active}'s anchor
     * @return the intent to apply
     */
    static ScheduleIntent decide(@Nullable ScheduleSegment active, @Nullable String currentSegmentId,
                                 SchedulePhase phase, boolean viewed, boolean atAnchor) {
        if (active == null) {
            return currentSegmentId != null || phase != SchedulePhase.IDLE ? new Idle() : new Hold();
        }

        if (!active.id().equals(currentSegmentId)) {
            if (active.wander()) return new Wander(active);
            return !viewed || (active.path().isEmpty() && atAnchor) ? new Settle(active) : new Transit(active);
        }

        if (!viewed) {
            return phase == SchedulePhase.TRANSIT ? new Settle(active) : new Hold();
        }
        return phase == SchedulePhase.WANDER || phase == SchedulePhase.TRANSIT
                ? new Advance(active)
                : new Hold();
    }
}
