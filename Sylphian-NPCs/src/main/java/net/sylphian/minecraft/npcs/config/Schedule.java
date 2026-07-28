package net.sylphian.minecraft.npcs.config;

import net.kyori.adventure.text.Component;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * A placed NPC's daily schedule: ordered {@link ScheduleSegment}s evaluated against the NPC's world
 * time. The first segment whose window contains the current time wins; when none match, the
 * {@code defaultSegmentId} segment is used, or the NPC idles if that is unset.
 *
 * @param segments         the day's segments, in priority order
 * @param defaultSegmentId the segment to fall back to when no window matches, or null
 * @param busyMessage      the schedule-wide action-bar message for unavailable interactions, or null
 */
public record Schedule(
        List<ScheduleSegment> segments,
        @Nullable String defaultSegmentId,
        @Nullable Component busyMessage) {}
