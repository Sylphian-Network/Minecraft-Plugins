package net.sylphian.minecraft.quests.objective;

import net.sylphian.minecraft.quests.api.ObjectiveLabels;
import net.sylphian.minecraft.quests.api.ObjectiveServices;
import net.sylphian.minecraft.quests.api.QuestObjective;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;

/** Kill {@code amount} of an entity type. Advanced by {@code kill} progress reports. */
public record KillObjective(String id, EntityType entity, int amount) implements QuestObjective {

    @Override public String typeId() { return "kill"; }
    @Override public boolean eventTracked() { return true; }
    @Override public int requiredCount() { return amount; }

    @Override
    public int current(Player player, int stored, ObjectiveServices services) {
        return stored;
    }

    @Override
    public boolean matches(String token) {
        return entity.getKey().toString().equals(token);
    }

    @Override
    public String label(Player player) {
        return "Defeat " + ObjectiveLabels.friendly(entity.name());
    }
}
