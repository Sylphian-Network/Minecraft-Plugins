package net.sylphian.minecraft.npcs.movement;

import net.sylphian.minecraft.npcs.config.MovementSpec;
import net.sylphian.minecraft.npcs.config.Schedule;
import net.sylphian.minecraft.npcs.config.ScheduleClock;
import net.sylphian.minecraft.npcs.render.NpcEntity;
import net.sylphian.minecraft.npcs.render.NpcRenderer;
import org.bukkit.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Drives every NPC whose position changes over time, fixed routes and daily schedules alike, on one
 * tick. Movers are grouped by dimension so a schedule's world clock is read once per world rather
 * than once per NPC. All work runs on the main thread.
 */
public final class NpcPositionController {

    private final NpcRenderer renderer;
    private volatile List<DimensionGroup> groups = List.of();

    public NpcPositionController(NpcRenderer renderer) {
        this.renderer = renderer;
    }

    /** Rebuilds movers from the renderer's current entities. Call after the renderer (re)builds. */
    public void build() {
        Map<String, List<PositionMover>> grouped = new LinkedHashMap<>();
        Map<String, Integer> ticks = new HashMap<>();

        for (NpcEntity entity : renderer.entities()) {
            String dimension = entity.dimension();
            PositionMover mover = null;
            Schedule schedule = entity.schedule();
            if (schedule != null && !schedule.segments().isEmpty()) {
                int now = ticks.computeIfAbsent(dimension, NpcPositionController::dayTick);
                mover = new ScheduledMover(entity, schedule, now);
            } else {
                MovementSpec spec = entity.movement();
                if (spec != null && spec.waypoints().size() >= 2) {
                    mover = new RouteMover(entity, spec);
                }
            }
            if (mover != null) {
                grouped.computeIfAbsent(dimension, d -> new ArrayList<>()).add(mover);
            }
        }

        List<DimensionGroup> built = new ArrayList<>(grouped.size());
        grouped.forEach((dimension, movers) -> built.add(new DimensionGroup(
                dimension,
                movers.stream().anyMatch(ScheduledMover.class::isInstance),
                List.copyOf(movers))));
        groups = List.copyOf(built);
    }

    /** @return true if any placed NPC moves or is scheduled, so the position task is worth scheduling */
    public boolean anyMovers() {
        return !groups.isEmpty();
    }

    /** Advances every mover one step. */
    public void tick() {
        for (DimensionGroup group : groups) {
            int now = group.scheduled() ? dayTick(group.dimension()) : -1;
            for (PositionMover mover : group.movers()) {
                mover.advance(renderer, now);
            }
        }
    }

    /**
     * Reads the live state of every scheduled NPC.
     *
     * @return one status per scheduled placement, in build order; empty if none are scheduled
     */
    public List<ScheduleStatus> scheduleStatus() {
        List<ScheduleStatus> statuses = new ArrayList<>();
        for (DimensionGroup group : groups) {
            if (!group.scheduled()) continue;
            int now = dayTick(group.dimension());
            for (PositionMover mover : group.movers()) {
                if (mover instanceof ScheduledMover scheduled) {
                    statuses.add(scheduled.status(now));
                }
            }
        }
        return List.copyOf(statuses);
    }

    /** @return the dimension's current day tick, or -1 if it has no loaded world */
    private static int dayTick(String dimension) {
        World world = NpcEntity.resolveWorld(dimension);
        return world == null ? -1 : (int) (world.getTime() % ScheduleClock.TICKS_PER_DAY);
    }

    private record DimensionGroup(String dimension, boolean scheduled, List<PositionMover> movers) {
    }
}
