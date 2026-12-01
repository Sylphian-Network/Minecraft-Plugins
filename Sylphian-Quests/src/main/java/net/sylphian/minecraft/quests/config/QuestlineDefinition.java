package net.sylphian.minecraft.quests.config;

import net.kyori.adventure.text.Component;

import java.util.LinkedHashMap;
import java.util.List;

/**
 * A named chain of quests. Each step unlocks once its predecessors within the line
 * are completed; the whole line can require other questlines to be fully completed
 * first. Authored either as a linear {@code steps: [a, b, c]} list or an explicit
 * {@code steps: { a: { next: [b] } }} map for branching.
 *
 * @param id       the questline id
 * @param name     display name
 * @param requires other questline ids that must be fully completed before this line opens
 * @param steps    the steps keyed by quest id, in authored order
 */
public record QuestlineDefinition(
        String id,
        Component name,
        List<String> requires,
        LinkedHashMap<String, QuestlineStep> steps) {
}
