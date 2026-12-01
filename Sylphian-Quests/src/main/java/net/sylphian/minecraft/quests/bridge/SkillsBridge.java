package net.sylphian.minecraft.quests.bridge;

import net.sylphian.minecraft.skills.api.SkillsProvider;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * {@link SkillsAccess} backed by Sylphian-Skills. Only instantiate behind a runtime
 * presence check for Sylphian-Skills.
 */
public final class SkillsBridge implements SkillsAccess {

    @Override
    public int level(UUID player, String skillId) {
        return SkillsProvider.get().getCachedLevel(player, skillId);
    }

    @Override
    public void awardXp(Player player, String skillId, long amount) {
        SkillsProvider.get().awardXP(player, skillId, amount);
    }
}
