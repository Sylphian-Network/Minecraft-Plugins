package net.sylphian.minecraft.quests.config;

import net.kyori.adventure.text.Component;
import net.sylphian.minecraft.quests.api.QuestObjective;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One quest, parsed from config.
 *
 * @param id             the quest id
 * @param name           display name (MiniMessage)
 * @param description    short description (MiniMessage)
 * @param giverNpc       the Sylphian-NPCs npc id that offers and turns in this quest
 * @param requires       quest ids, and condition expressions (any entry containing {@code ':'}),
 *                       that must hold before this quest is offered
 * @param repeatable     whether the quest can be taken again after completion
 * @param cooldownSeconds minimum seconds between completions when repeatable (0 = none)
 * @param objectives     the objectives, in display order
 * @param objectiveConditions objective id to the condition gating it; absent means always active
 * @param rewards        the rewards granted on completion, each with its own optional gate
 * @param dialogue       the per-state conversation lines
 * @param onAccept       flag changes applied when the quest is accepted
 * @param onComplete     flag changes applied when the quest is turned in
 */
public record QuestDefinition(
        String id,
        Component name,
        Component description,
        String giverNpc,
        List<String> requires,
        boolean repeatable,
        long cooldownSeconds,
        List<QuestObjective> objectives,
        Map<String, String> objectiveConditions,
        List<QuestRewardEntry> rewards,
        QuestDialogueText dialogue,
        FlagEffects onAccept,
        FlagEffects onComplete) {

    /** @return the condition gating an objective, or null when it is always active */
    public @Nullable String conditionFor(String objectiveId) {
        return objectiveConditions.get(objectiveId);
    }

    /** @return every flag key this quest writes, across both lifecycle points */
    public Set<String> writtenFlags() {
        Set<String> keys = new LinkedHashSet<>(onAccept.keys());
        keys.addAll(onComplete.keys());
        return keys;
    }
}
