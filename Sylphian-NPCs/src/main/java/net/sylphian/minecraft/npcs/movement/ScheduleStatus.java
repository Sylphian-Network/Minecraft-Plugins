package net.sylphian.minecraft.npcs.movement;

import net.sylphian.minecraft.npcs.config.Waypoint;
import org.jspecify.annotations.Nullable;

/**
 * A live read of one scheduled NPC's runtime state, for the schedule debug command.
 *
 * @param npcId     the NPC's config id
 * @param dimension the placement's dimension
 * @param dayTick   the world's current day tick, or -1 if its world is not loaded
 * @param segmentId the active segment's id, or null if none is active
 * @param phase     what the NPC is currently doing
 * @param available whether the NPC accepts interaction right now
 * @param x         the NPC's live x
 * @param y         the NPC's live y
 * @param z         the NPC's live z
 * @param anchor    the active segment's settle spot, or null while wandering or idle
 * @param viewers   how many players are currently shown this NPC
 */
public record ScheduleStatus(
        String npcId,
        String dimension,
        int dayTick,
        @Nullable String segmentId,
        SchedulePhase phase,
        boolean available,
        double x,
        double y,
        double z,
        @Nullable Waypoint anchor,
        int viewers) {

    /** @return the distance from the NPC to its anchor, or -1 when the active segment has none */
    public double distanceToAnchor() {
        if (anchor == null) return -1;
        double dx = anchor.x() - x;
        double dy = anchor.y() - y;
        double dz = anchor.z() - z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
