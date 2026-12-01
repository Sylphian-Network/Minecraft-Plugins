package net.sylphian.minecraft.npcs.movement;

import net.sylphian.minecraft.npcs.config.MovementSpec;
import net.sylphian.minecraft.npcs.render.NpcEntity;
import net.sylphian.minecraft.npcs.render.NpcRenderer;

/** Drives an NPC that walks one authored route for its whole life, with no schedule on top. */
final class RouteMover implements PositionMover {

    private final RouteWalker walker;

    RouteMover(NpcEntity entity, MovementSpec spec) {
        this.walker = new RouteWalker(entity);
        walker.start(new Route(spec, entity.x(), entity.y(), entity.z()));
    }

    @Override
    public void advance(NpcRenderer renderer, int now) {
        walker.step(renderer);
    }
}
