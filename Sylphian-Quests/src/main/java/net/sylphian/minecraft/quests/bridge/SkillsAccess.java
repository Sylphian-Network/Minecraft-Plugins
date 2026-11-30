package net.sylphian.minecraft.quests.bridge;

import org.bukkit.entity.Player;

import java.util.UUID;

/** Reads skill levels and awards XP via Sylphian-Skills. Absent when that plugin is not installed. */
public interface SkillsAccess {

    /**
     * Returns a player's current level in a skill from the cached value.
     *
     * @param player  the player's UUID
     * @param skillId the skill id
     * @return the current level, or 0 if not loaded
     */
    int level(UUID player, String skillId);

    /**
     * Awards XP to a player. Must be called on the main thread.
     *
     * @param player  the player
     * @param skillId the skill id
     * @param amount  a positive XP amount
     */
    void awardXp(Player player, String skillId, long amount);
}
