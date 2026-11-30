package net.sylphian.minecraft.quests.objective;

import net.sylphian.minecraft.quests.api.ObjectiveServices;
import net.sylphian.minecraft.quests.api.QuestObjective;
import org.bukkit.entity.Player;

/**
 * Placeholder for an objective whose {@code type:} has no registered kind, either because
 * the contributing plugin is absent or because it has not registered yet. Never satisfiable,
 * so the quest cannot be trivially turned in; it is replaced by the real objective if the kind
 * is registered and the config re-parses. Snapshot, so it never persists progress under its
 * temporary id.
 */
public record UnresolvedObjective(String id, String typeId) implements QuestObjective {

    @Override public boolean eventTracked() { return false; }
    @Override public int requiredCount() { return 1; }

    @Override
    public int current(Player player, int stored, ObjectiveServices services) {
        return 0;
    }

    @Override
    public String label(Player player) {
        return "Unavailable objective (" + typeId + ")";
    }
}
