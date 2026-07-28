package net.sylphian.minecraft.npcs.movement;

import net.sylphian.minecraft.npcs.render.NpcEntity;
import net.sylphian.minecraft.npcs.render.NpcRenderer;
import org.jspecify.annotations.Nullable;

/**
 * Walks one NPC along a {@link Route}: advances the route a tick's worth, pushes the new position to
 * the NPC's viewers, and asks the renderer to reconcile viewers when the NPC crosses a chunk
 * boundary, since a moving NPC can enter a stationary player's range with no player-move event to
 * trigger the usual reconciliation. Shared by every mover so route handling lives in one place.
 */
final class RouteWalker {

    private static final double TICK_INTERVAL_SECONDS = 2.0 / 20.0;

    private final NpcEntity entity;

    private @Nullable Route route;
    private int chunkX;
    private int chunkZ;

    RouteWalker(NpcEntity entity) {
        this.entity = entity;
    }

    /** Starts walking a route, which begins at the NPC's current position. */
    void start(Route route) {
        this.route = route;
        this.chunkX = chunkOf(entity.x());
        this.chunkZ = chunkOf(entity.z());
    }

    /** Drops the current route, leaving the NPC where it stands. */
    void stop() {
        this.route = null;
    }

    /**
     * Advances one step and pushes it to every viewer. Does nothing without a live route.
     *
     * @param renderer the renderer, to reconcile viewers on a chunk cross
     * @return true if the route finished on this step
     */
    boolean step(NpcRenderer renderer) {
        Route current = route;
        if (current == null || current.done()) return false;

        current.advance(TICK_INTERVAL_SECONDS);
        entity.moveTo(current.x(), current.y(), current.z(), current.yaw());

        int newChunkX = chunkOf(entity.x());
        int newChunkZ = chunkOf(entity.z());
        if (newChunkX != chunkX || newChunkZ != chunkZ) {
            chunkX = newChunkX;
            chunkZ = newChunkZ;
            renderer.reconcileViewersFor(entity);
        }
        return current.done();
    }

    private static int chunkOf(double coord) {
        return Math.floorDiv((int) Math.floor(coord), 16);
    }
}
