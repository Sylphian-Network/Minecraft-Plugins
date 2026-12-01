package net.sylphian.minecraft.cooking.objective;

import net.sylphian.minecraft.quests.api.ObjectiveContext;
import net.sylphian.minecraft.quests.api.ObjectiveType;
import net.sylphian.minecraft.quests.api.QuestObjective;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/** Parses {@code type: cook} objectives contributed by Sylphian-Cooking. */
public final class CookObjectiveType implements ObjectiveType {

    @Override public String typeId() { return "cook"; }
    @Override public String namespace() { return "sylphian-cooking"; }

    @Override
    public @Nullable QuestObjective parse(ObjectiveContext ctx) {
        String raw = ctx.string("recipe");
        int amount = ctx.integer("amount", 1);
        if (raw == null || raw.isBlank()) {
            ctx.warn("cook objective has no 'recipe'; skipping it.");
            return null;
        }
        String recipeId = raw.trim();
        if (recipeId.equals("*")) recipeId = "any";
        return new CookObjective(ctx.idOr("cook:" + recipeId.toLowerCase(Locale.ROOT)), recipeId, Math.max(1, amount));
    }
}
