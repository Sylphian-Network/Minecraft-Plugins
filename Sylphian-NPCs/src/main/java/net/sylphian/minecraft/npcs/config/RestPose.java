package net.sylphian.minecraft.npcs.config;

import com.github.retrooper.packetevents.protocol.entity.pose.EntityPose;

/**
 * A resting pose a scheduled NPC holds once it settles at a spot. {@link #SIT} is rendered by
 * mounting the NPC on an invisible seat entity (a humanoid has no native sitting pose); the others
 * map to an {@link EntityPose} sent as metadata. {@link #STAND} clears any pose and dismounts.
 */
public enum RestPose {

    STAND(EntityPose.STANDING, false),
    SIT(EntityPose.STANDING, true),
    CROUCH(EntityPose.CROUCHING, false),
    SLEEP(EntityPose.SLEEPING, false),
    SWIM(EntityPose.SWIMMING, false);

    private final EntityPose pose;
    private final boolean seated;

    RestPose(EntityPose pose, boolean seated) {
        this.pose = pose;
        this.seated = seated;
    }

    /** @return the metadata pose to send; ignored when {@link #seated()} is true (mounting drives the sit) */
    public EntityPose pose() {
        return pose;
    }

    /** @return true if this pose is produced by seat-mounting rather than pose metadata */
    public boolean seated() {
        return seated;
    }
}
