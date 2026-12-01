package net.sylphian.minecraft.npcs.movement;

import com.github.retrooper.packetevents.protocol.entity.pose.EntityPose;
import net.kyori.adventure.text.Component;
import net.sylphian.minecraft.npcs.config.MovementSpec;
import net.sylphian.minecraft.npcs.config.MovementType;
import net.sylphian.minecraft.npcs.config.RestPose;
import net.sylphian.minecraft.npcs.config.Schedule;
import net.sylphian.minecraft.npcs.config.ScheduleClock;
import net.sylphian.minecraft.npcs.config.ScheduleSegment;
import net.sylphian.minecraft.npcs.config.Waypoint;
import net.sylphian.minecraft.npcs.render.NpcEntity;
import net.sylphian.minecraft.npcs.render.NpcRenderer;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Drives one scheduled NPC: each tick it resolves the active segment from the NPC's world time and,
 * on a segment change, hands its {@link RouteWalker} a wander loop or a walk to a settle spot; on
 * arrival it applies the segment's pose and availability. The NPC's placement position at build time
 * is its home anchor, used when a stationed segment declares no explicit anchor.
 */
final class ScheduledMover implements PositionMover {

    private static final double ARRIVE_EPSILON_SQ = 1.0e-4;

    private final NpcEntity entity;
    private final Schedule schedule;
    private final RouteWalker walker;
    private final Waypoint home;

    private @Nullable String currentSegmentId;
    private SchedulePhase phase = SchedulePhase.IDLE;

    ScheduledMover(NpcEntity entity, Schedule schedule, int now) {
        this.entity = entity;
        this.schedule = schedule;
        this.walker = new RouteWalker(entity);
        this.home = new Waypoint(entity.x(), entity.y(), entity.z());
        initState(now);
    }

    /**
     * Sets the entity's initial visual state to its active segment without sending packets, so the
     * first spawn already shows the correct spot and pose. Called once at build, before any viewer.
     *
     * @param now the NPC world's current day tick, or -1 if its world is not loaded
     */
    private void initState(int now) {
        if (now < 0) return;
        ScheduleSegment active = ScheduleClock.activeSegment(schedule.segments(), now, schedule.defaultSegmentId());
        if (active == null) {
            entity.initState(home.x(), home.y(), home.z(), 0f, EntityPose.STANDING, false, false);
            phase = SchedulePhase.IDLE;
            return;
        }
        currentSegmentId = active.id();
        if (active.wander()) {
            entity.initState(home.x(), home.y(), home.z(), 0f, EntityPose.STANDING, false, true);
            startWander(active);
        } else {
            Waypoint anchor = anchor(active);
            RestPose rest = active.pose();
            entity.initState(anchor.x(), anchor.y(), anchor.z(), active.anchorYaw(),
                    rest.seated() ? EntityPose.STANDING : rest.pose(), active.available(), false);
            if (rest.seated()) entity.sit();
            phase = SchedulePhase.SETTLED;
        }
    }

    /** Advances one tick: decide what this NPC should be doing, then apply it. */
    @Override
    public void advance(NpcRenderer renderer, int now) {
        if (now < 0) return;

        ScheduleSegment active = ScheduleClock.activeSegment(schedule.segments(), now, schedule.defaultSegmentId());
        ScheduleIntent intent = ScheduleIntent.decide(active, currentSegmentId, phase,
                !entity.viewers().isEmpty(), active != null && atPoint(anchor(active)));

        switch (intent) {
            case ScheduleIntent.Wander(ScheduleSegment segment) -> {
                enterWander(segment);
                currentSegmentId = segment.id();
            }
            case ScheduleIntent.Transit(ScheduleSegment segment) -> {
                enterTransit(segment);
                currentSegmentId = segment.id();
            }
            case ScheduleIntent.Settle(ScheduleSegment segment) -> {
                arrive(segment, renderer);
                currentSegmentId = segment.id();
            }
            case ScheduleIntent.Idle _ -> {
                enterIdle();
                currentSegmentId = null;
            }
            case ScheduleIntent.Advance(ScheduleSegment segment) -> {
                if (walker.step(renderer) && phase == SchedulePhase.TRANSIT) settle(segment);
            }
            case ScheduleIntent.Hold _ -> {
            }
        }
    }

    /**
     * Reads this NPC's live schedule state.
     *
     * @param now the NPC world's current day tick, or -1 if its world is not loaded
     * @return the snapshot, resolving the active segment's anchor when it has one
     */
    ScheduleStatus status(int now) {
        ScheduleSegment active = now < 0 ? null
                : ScheduleClock.activeSegment(schedule.segments(), now, schedule.defaultSegmentId());
        Waypoint anchor = active == null || active.wander() ? null : anchor(active);
        return new ScheduleStatus(entity.npcId(), entity.dimension(), now,
                active == null ? null : active.id(), phase, entity.isAvailable(),
                entity.x(), entity.y(), entity.z(), anchor, entity.viewers().size());
    }

    private void enterWander(ScheduleSegment segment) {
        beginWalking(segment);
        startWander(segment);
    }

    private void enterTransit(ScheduleSegment segment) {
        beginWalking(segment);
        List<Waypoint> points = new ArrayList<>(segment.path());
        points.add(anchor(segment));
        walker.start(new Route(new MovementSpec(MovementType.ROUTE, segment.speed(), false, points),
                entity.x(), entity.y(), entity.z()));
        phase = SchedulePhase.TRANSIT;
    }

    /** Clears any rest pose and marks the NPC busy for the walk ahead. */
    private void beginWalking(ScheduleSegment segment) {
        entity.stand();
        entity.applyPose(EntityPose.STANDING);
        entity.setMoving(true);
        entity.setAvailability(false, busyMessage(segment));
    }

    private void startWander(ScheduleSegment segment) {
        walker.start(new Route(
                new MovementSpec(MovementType.ROUTE, segment.speed(), segment.loop(), segment.waypoints()),
                entity.x(), entity.y(), entity.z()));
        phase = SchedulePhase.WANDER;
    }

    /** Places the NPC on the segment's anchor if it is not already there, then settles it. */
    private void arrive(ScheduleSegment segment, NpcRenderer renderer) {
        Waypoint anchor = anchor(segment);
        boolean jumped = !atPoint(anchor);
        if (jumped) {
            entity.moveTo(anchor.x(), anchor.y(), anchor.z(), segment.anchorYaw());
        }
        settle(segment);
        if (jumped) {
            renderer.reconcileViewersFor(entity);
        }
    }

    private void settle(ScheduleSegment segment) {
        walker.stop();
        phase = SchedulePhase.SETTLED;
        entity.face(segment.anchorYaw());
        entity.syncPosition();
        RestPose rest = segment.pose();
        if (rest.seated()) {
            entity.applyPose(EntityPose.STANDING);
            entity.sit();
        } else {
            entity.stand();
            entity.applyPose(rest.pose());
        }
        entity.setMoving(false);
        entity.setAvailability(segment.available(), busyMessage(segment));
    }

    private void enterIdle() {
        walker.stop();
        phase = SchedulePhase.IDLE;
        entity.stand();
        entity.applyPose(EntityPose.STANDING);
        entity.syncPosition();
        entity.setMoving(false);
        entity.setAvailability(false, schedule.busyMessage());
    }

    private Waypoint anchor(ScheduleSegment segment) {
        return segment.anchor() != null ? segment.anchor() : home;
    }

    private boolean atPoint(Waypoint point) {
        double dx = point.x() - entity.x();
        double dy = point.y() - entity.y();
        double dz = point.z() - entity.z();
        return dx * dx + dy * dy + dz * dz < ARRIVE_EPSILON_SQ;
    }

    private @Nullable Component busyMessage(ScheduleSegment segment) {
        return segment.busyMessage() != null ? segment.busyMessage() : schedule.busyMessage();
    }
}
