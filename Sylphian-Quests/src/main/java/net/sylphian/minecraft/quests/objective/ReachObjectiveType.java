package net.sylphian.minecraft.quests.objective;

import net.sylphian.minecraft.quests.api.ObjectiveContext;
import net.sylphian.minecraft.quests.api.ObjectiveType;
import net.sylphian.minecraft.quests.api.QuestObjective;
import org.jspecify.annotations.Nullable;

/** Parses {@code type: reach} objectives. */
public final class ReachObjectiveType implements ObjectiveType {

    @Override public String typeId() { return "reach"; }
    @Override public String namespace() { return "sylphian-quests"; }

    @Override
    public @Nullable QuestObjective parse(ObjectiveContext ctx) {
        String dimension = ctx.string("dimension");
        if (dimension == null || dimension.isBlank()) {
            ctx.warn("reach objective has no 'dimension'; skipping it.");
            return null;
        }
        return new ReachObjective(ctx.idOr("reach:" + dimension.trim()), dimension.trim());
    }
}
