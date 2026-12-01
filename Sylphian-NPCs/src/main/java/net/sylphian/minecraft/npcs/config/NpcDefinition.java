package net.sylphian.minecraft.npcs.config;

import com.github.retrooper.packetevents.protocol.entity.pose.EntityPose;
import net.kyori.adventure.text.Component;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.Map;

/**
 * One NPC type from config.
 *
 * @param id              the canonical NPC id
 * @param type            {@code "PLAYER"} for a skinned humanoid, or a vanilla entity type name
 * @param name            the floating custom name, or null
 * @param skin            the skin source (player-type only), or null
 * @param lookAtPlayers   whether the NPC rotates to face nearby viewers
 * @param interaction     what happens on right-click, or null for a purely decorative NPC
 * @param equipment       resolved held items and armour keyed by slot; empty for none. Only
 *                        humanoid/mob models render equipment (e.g. an IRON_GOLEM ignores it)
 * @param pose            the static body pose; {@code STANDING} for the default. Which poses
 *                        render depends on the model (player models honour CROUCHING/SWIMMING/SLEEPING)
 * @param swingOnInteract whether the NPC swings its arm when a player right-clicks it
 * @param policy          permission and cooldown gating for interactions
 */
public record NpcDefinition(
        String id,
        String type,
        @Nullable Component name,
        @Nullable SkinSpec skin,
        boolean lookAtPlayers,
        @Nullable Interaction interaction,
        Map<EquipmentSlot, ItemStack> equipment,
        EntityPose pose,
        boolean swingOnInteract,
        InteractionPolicy policy) {

    /** @return true if this NPC is rendered as a skinned player model */
    public boolean isPlayer() {
        return type.equalsIgnoreCase("PLAYER");
    }
}
