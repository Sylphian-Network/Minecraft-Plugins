package net.sylphian.minecraft.quests.config;

import java.util.List;

/**
 * One step in a questline: a quest plus the branches it unlocks on completion.
 *
 * @param questId the quest at this step
 * @param next    successor edges unlocked when this step is completed; empty for a terminal step
 */
public record QuestlineStep(String questId, List<StepBranch> next) {
}
