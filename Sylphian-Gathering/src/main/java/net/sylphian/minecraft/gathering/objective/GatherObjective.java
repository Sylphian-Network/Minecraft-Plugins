package net.sylphian.minecraft.gathering.objective;

import net.sylphian.minecraft.quests.api.ObjectiveLabels;
import net.sylphian.minecraft.quests.api.ObjectiveServices;
import net.sylphian.minecraft.quests.api.QuestObjective;
import org.bukkit.entity.Player;

/**
 * Gather {@code amount} of a namespaced item from Sylphian-Gathering nodes. Event-tracked:
 * advanced by {@code gather} progress reports keyed on the harvested item id.
 */
public record GatherObjective(String id, String itemId, int amount) implements QuestObjective {

    @Override public String typeId() { return "gather"; }
    @Override public boolean eventTracked() { return true; }
    @Override public int requiredCount() { return amount; }

    @Override
    public int current(Player player, int stored, ObjectiveServices services) {
        return stored;
    }

    @Override
    public boolean matches(String token) {
        return itemId.equals(token);
    }

    @Override
    public String label(Player player) {
        return "Gather " + ObjectiveLabels.shortItemName(itemId);
    }
}
