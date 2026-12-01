package net.sylphian.minecraft.quests.objective;

import net.sylphian.minecraft.quests.api.ObjectiveContext;
import net.sylphian.minecraft.quests.api.ObjectiveType;
import net.sylphian.minecraft.quests.api.ObjectiveValidation;
import net.sylphian.minecraft.quests.api.QuestObjective;
import net.sylphian.minecraft.quests.config.Issue;
import net.sylphian.minecraft.quests.item.QuestItemMatcher;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** Parses {@code type: collect} objectives. */
public final class CollectObjectiveType implements ObjectiveType {

    @Override public String typeId() { return "collect"; }
    @Override public String namespace() { return "sylphian-quests"; }

    @Override
    public @Nullable QuestObjective parse(ObjectiveContext ctx) {
        String item = ctx.string("item");
        int amount = ctx.integer("amount", 1);
        String itemId = item == null ? null : item.trim();
        if (itemId == null || !QuestItemMatcher.isValidReference(itemId)) {
            ctx.warn("collect objective has an invalid 'item' ('" + item
                    + "'); expected <namespace>:<id> with a namespace of a-z, 0-9, '.', '_', '-'. Skipping it.");
            return null;
        }
        return new CollectObjective(ctx.idOr("collect:" + itemId), itemId, Math.max(1, amount));
    }

    @Override
    public List<Issue> validate(QuestObjective objective, ObjectiveValidation validation) {
        if (objective instanceof CollectObjective collect && !validation.itemKnown(collect.itemId())) {
            return List.of(new Issue(Issue.Severity.WARN, validation.where(),
                    "collect objective item '" + collect.itemId() + "' is not a registered item"));
        }
        return List.of();
    }
}
