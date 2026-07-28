package net.sylphian.minecraft.npcs.config;

import org.jspecify.annotations.Nullable;

/**
 * A placed instance of an NPC in the world.
 *
 * @param npcId     the NPC type id to render here
 * @param dimension the target dimension name (resolved to the {@code sylphian:<name>} world,
 *                  falling back to a plain world name)
 * @param movement  the optional route this instance walks, or null if it stays put
 * @param schedule  the optional daily schedule; when set it drives movement and pose, and
 *                  {@code movement} is ignored
 */
public record NpcPlacement(String npcId, String dimension, double x, double y, double z,
                           float yaw, float pitch, @Nullable MovementSpec movement,
                           @Nullable Schedule schedule) {}
