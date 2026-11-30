package net.sylphian.minecraft.quests.objective;

import net.sylphian.minecraft.quests.api.ObjectiveServices;
import net.sylphian.minecraft.quests.api.QuestObjective;
import org.bukkit.entity.Player;

/**
 * Enter a dimension. Binary: satisfied once the player has been there. Advanced by the
 * engine's world-change and join hooks rather than through {@code reportProgress}.
 */
public record ReachObjective(String id, String dimension) implements QuestObjective {

    @Override public String typeId() { return "reach"; }
    @Override public boolean eventTracked() { return true; }
    @Override public int requiredCount() { return 1; }

    @Override
    public int current(Player player, int stored, ObjectiveServices services) {
        return stored;
    }

    @Override
    public String label(Player player) {
        return "Travel to " + dimension;
    }
}
