package net.sylphian.minecraft.quests.objective;

import net.sylphian.minecraft.quests.api.ObjectiveLabels;
import net.sylphian.minecraft.quests.api.ObjectiveServices;
import net.sylphian.minecraft.quests.api.QuestObjective;
import org.bukkit.entity.Player;

/** Reach a level in a skill. Checked live against the player's current level. */
public record SkillObjective(String id, String skillId, int level) implements QuestObjective {

    @Override public String typeId() { return "skill"; }
    @Override public boolean eventTracked() { return false; }
    @Override public int requiredCount() { return level; }

    @Override
    public int current(Player player, int stored, ObjectiveServices services) {
        return services.skills() == null ? 0 : services.skills().level(player.getUniqueId(), skillId);
    }

    @Override
    public String label(Player player) {
        return "Reach " + ObjectiveLabels.friendly(skillId) + " level " + level;
    }
}
