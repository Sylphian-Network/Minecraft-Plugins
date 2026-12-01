package net.sylphian.minecraft.cooking.objective;

import net.sylphian.minecraft.quests.api.ObjectiveLabels;
import net.sylphian.minecraft.quests.api.ObjectiveServices;
import net.sylphian.minecraft.quests.api.QuestObjective;
import org.bukkit.entity.Player;

/**
 * Cook {@code amount} of a recipe, matched by its recipe id. Event-tracked: advanced by
 * {@code cook} progress reports. A {@code recipeId} of {@code "any"} counts any cook.
 */
public record CookObjective(String id, String recipeId, int amount) implements QuestObjective {

    @Override public String typeId() { return "cook"; }
    @Override public boolean eventTracked() { return true; }
    @Override public int requiredCount() { return amount; }

    @Override
    public int current(Player player, int stored, ObjectiveServices services) {
        return stored;
    }

    @Override
    public boolean matches(String token) {
        return recipeId.equals("any") || recipeId.equals(token);
    }

    @Override
    public String label(Player player) {
        return recipeId.equals("any") ? "Cook any recipe" : "Cook " + ObjectiveLabels.friendly(recipeId);
    }
}
