package net.sylphian.minecraft.npcs.config;

import net.kyori.adventure.text.Component;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * One time-windowed block of a scheduled NPC's day. The window is in in-game ticks (0-23999, where
 * 06:00 is tick 0) and may wrap past midnight when {@code fromTick > toTick}.
 *
 * <p>The kind is derived: a segment with two or more {@code waypoints} is a wander (walks the loop,
 * never settles); otherwise it is stationed (walks {@code path} then {@code anchor}, then holds
 * {@code pose}). {@code anchor} defaults to the placement position when null.</p>
 *
 * @param id          unique id within the schedule, used to select a default segment
 * @param fromTick    window start tick (inclusive)
 * @param toTick      window end tick (exclusive)
 * @param available   whether the NPC is open to interaction while settled in this segment
 * @param pose        the resting pose held once settled (stationed only)
 * @param anchor      the settle spot, or null to use the placement position
 * @param anchorYaw   the body yaw faced once settled
 * @param path        optional waypoints walked to reach {@code anchor}
 * @param waypoints   the wander loop; two or more makes this a wander segment
 * @param speed       travel speed in blocks per second
 * @param loop        whether a wander returns to its first waypoint after the last
 * @param busyMessage optional action-bar message shown when interacted while unavailable
 */
public record ScheduleSegment(
        String id,
        int fromTick,
        int toTick,
        boolean available,
        RestPose pose,
        @Nullable Waypoint anchor,
        float anchorYaw,
        List<Waypoint> path,
        List<Waypoint> waypoints,
        double speed,
        boolean loop,
        @Nullable Component busyMessage) {

    /** @return true if this segment wanders a looping route rather than settling at a spot */
    public boolean wander() {
        return waypoints.size() >= 2;
    }
}
