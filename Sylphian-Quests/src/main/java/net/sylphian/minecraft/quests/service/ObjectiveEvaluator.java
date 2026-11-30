package net.sylphian.minecraft.quests.service;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.sylphian.minecraft.quests.api.ObjectiveServices;
import net.sylphian.minecraft.quests.api.QuestObjective;
import net.sylphian.minecraft.quests.api.TurnInResult;
import org.bukkit.entity.Player;

/**
 * Evaluates whether objectives are satisfied and renders their progress lines.
 * Type-specific logic lives on each {@link QuestObjective}; this coordinates the shared
 * progress rendering and holds the soft-dep accessors objectives read live from.
 */
public final class ObjectiveEvaluator {

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private final ObjectiveServices services;

    public ObjectiveEvaluator(ObjectiveServices services) {
        this.services = services;
    }

    /** @return true if the objective is met */
    public boolean satisfied(Player player, QuestObjective objective, int stored) {
        return current(player, objective, stored) >= objective.requiredCount();
    }

    /** @return the current progress value (uncapped) for the objective */
    public int current(Player player, QuestObjective objective, int stored) {
        return objective.current(player, stored, services);
    }

    /**
     * Runs the objective's turn-in hook (e.g. a collect objective consuming its items).
     *
     * @return what the hook did, and how to undo it if the completion write fails
     */
    public TurnInResult onTurnIn(Player player, QuestObjective objective) {
        return objective.onTurnIn(player, services);
    }

    /** @return a coloured one-line description of the objective and its progress */
    public Component describe(Player player, QuestObjective objective, int stored) {
        int required = objective.requiredCount();
        int current = Math.min(current(player, objective, stored), required);
        boolean done = current >= required;
        String colour = done ? "<green>" : "<gray>";
        String mark = done ? "✔" : "•";
        return MINI.deserialize(colour + mark + " " + MINI.escapeTags(objective.label(player))
                + " <dark_gray>(" + current + "/" + required + ")");
    }
}
