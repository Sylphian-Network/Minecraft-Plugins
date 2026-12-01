package net.sylphian.minecraft.npcs.movement;

import net.sylphian.minecraft.npcs.config.MovementSpec;
import net.sylphian.minecraft.npcs.config.Waypoint;

import java.util.List;

/**
 * Pure route-following state for one NPC: an interpolated position that advances toward the
 * next waypoint each step, wrapping to the first waypoint when the route loops or stopping at
 * the last when it does not. Holds no Bukkit or packet state, so it is unit-testable on its own.
 */
public final class Route {

    private static final double ARRIVE_EPSILON = 1.0e-4;

    private final List<Waypoint> waypoints;
    private final double speed;
    private final boolean loop;

    private double x;
    private double y;
    private double z;
    private float yaw;
    private int targetIndex;
    private boolean done;

    /**
     * @param spec   the route definition (2+ waypoints)
     * @param startX the NPC's current x
     * @param startY the NPC's current y
     * @param startZ the NPC's current z
     */
    public Route(MovementSpec spec, double startX, double startY, double startZ) {
        this.waypoints = spec.waypoints();
        this.speed = spec.speed();
        this.loop = spec.loop();
        this.x = startX;
        this.y = startY;
        this.z = startZ;
        this.targetIndex = firstTarget();
    }

    /** Advances the position by {@code speed * dtSeconds} toward the current target waypoint. */
    public void advance(double dtSeconds) {
        if (done) return;

        Waypoint target = waypoints.get(targetIndex);
        double dx = target.x() - x;
        double dy = target.y() - y;
        double dz = target.z() - z;
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double step = speed * dtSeconds;

        if (distance <= step || distance < ARRIVE_EPSILON) {
            x = target.x();
            y = target.y();
            z = target.z();
            advanceTarget();
        } else {
            x += dx / distance * step;
            y += dy / distance * step;
            z += dz / distance * step;
        }
        if (dx != 0 || dz != 0) {
            yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        }
    }

    public double x() {
        return x;
    }

    public double y() {
        return y;
    }

    public double z() {
        return z;
    }

    public float yaw() {
        return yaw;
    }

    /** @return true once a non-looping route has reached its last waypoint and stopped */
    public boolean done() {
        return done;
    }

    private void advanceTarget() {
        int last = waypoints.size() - 1;
        if (targetIndex < last) {
            targetIndex++;
        } else if (loop) {
            targetIndex = 0;
        } else {
            done = true;
        }
    }

    /** Heads to the first waypoint the NPC is not already sitting on, so a spawn-on-route starts cleanly. */
    private int firstTarget() {
        Waypoint first = waypoints.get(0);
        double dx = first.x() - x;
        double dy = first.y() - y;
        double dz = first.z() - z;
        return (dx * dx + dy * dy + dz * dz) < ARRIVE_EPSILON ? 1 : 0;
    }
}
