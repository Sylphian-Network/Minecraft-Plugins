package net.sylphian.minecraft.gathering.objective;

import net.sylphian.minecraft.quests.api.ObjectiveContext;
import net.sylphian.minecraft.quests.api.ObjectiveType;
import net.sylphian.minecraft.quests.api.ObjectiveValidation;
import net.sylphian.minecraft.quests.api.QuestObjective;
import net.sylphian.minecraft.quests.config.Issue;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** Parses {@code type: gather} objectives contributed by Sylphian-Gathering. */
public final class GatherObjectiveType implements ObjectiveType {

    @Override public String typeId() { return "gather"; }
    @Override public String namespace() { return "sylphian-gathering"; }

    @Override
    public @Nullable QuestObjective parse(ObjectiveContext ctx) {
        String item = ctx.string("item");
        int amount = ctx.integer("amount", 1);
        if (item == null || item.indexOf(':') < 0) {
            ctx.warn("gather objective has an invalid 'item'; skipping it.");
            return null;
        }
        return new GatherObjective(ctx.idOr("gather:" + item.trim()), item.trim(), Math.max(1, amount));
    }

    @Override
    public List<Issue> validate(QuestObjective objective, ObjectiveValidation validation) {
        if (objective instanceof GatherObjective gather && !validation.itemKnown(gather.itemId())) {
            return List.of(new Issue(Issue.Severity.WARN, validation.where(),
                    "gather objective item '" + gather.itemId() + "' is not a registered item"));
        }
        return List.of();
    }
}
