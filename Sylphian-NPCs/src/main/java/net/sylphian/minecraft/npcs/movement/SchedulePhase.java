package net.sylphian.minecraft.npcs.movement;

/** What a scheduled NPC is doing right now, within its active segment. */
public enum SchedulePhase {

    /** Walking a wander segment's loop. */
    WANDER,

    /** Walking to a stationed segment's anchor. */
    TRANSIT,

    /** Holding a stationed segment's anchor and rest pose. */
    SETTLED,

    /** No segment is active, so the NPC stands where it is and takes no interaction. */
    IDLE
}
