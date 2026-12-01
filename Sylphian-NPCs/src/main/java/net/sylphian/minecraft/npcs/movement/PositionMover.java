package net.sylphian.minecraft.npcs.movement;

import net.sylphian.minecraft.npcs.render.NpcRenderer;

/** One NPC's position source: advances it a step each tick and pushes any change to its viewers. */
interface PositionMover {

    /**
     * Advances this NPC one tick.
     *
     * @param renderer the renderer, to reconcile viewers when the NPC moves out from under them
     * @param now      the day tick of the NPC's world, or -1 if that world is not loaded
     */
    void advance(NpcRenderer renderer, int now);
}
