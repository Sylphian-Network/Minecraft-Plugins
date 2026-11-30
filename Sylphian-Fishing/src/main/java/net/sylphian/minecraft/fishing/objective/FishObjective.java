package net.sylphian.minecraft.fishing.objective;

import net.sylphian.minecraft.quests.api.ObjectiveLabels;
import net.sylphian.minecraft.quests.api.ObjectiveServices;
import net.sylphian.minecraft.quests.api.QuestObjective;
import org.bukkit.entity.Player;

/**
 * Catch {@code amount} of a fish, matched by its loot-table id. Event-tracked: advanced
 * by {@code fish} progress reports. A {@code fishId} of {@code "any"} counts any catch.
 */
public record FishObjective(String id, String fishId, int amount) implements QuestObjective {

    @Override public String typeId() { return "fish"; }
    @Override public boolean eventTracked() { return true; }
    @Override public int requiredCount() { return amount; }

    @Override
    public int current(Player player, int stored, ObjectiveServices services) {
        return stored;
    }

    @Override
    public boolean matches(String token) {
        return fishId.equals("any") || fishId.equals(token);
    }

    @Override
    public String label(Player player) {
        return fishId.equals("any") ? "Catch any fish" : "Catch " + ObjectiveLabels.friendly(fishId);
    }
}
