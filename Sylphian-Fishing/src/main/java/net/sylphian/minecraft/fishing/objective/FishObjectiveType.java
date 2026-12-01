package net.sylphian.minecraft.fishing.objective;

import net.sylphian.minecraft.quests.api.ObjectiveContext;
import net.sylphian.minecraft.quests.api.ObjectiveType;
import net.sylphian.minecraft.quests.api.QuestObjective;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/** Parses {@code type: fish} objectives contributed by Sylphian-Fishing. */
public final class FishObjectiveType implements ObjectiveType {

    @Override public String typeId() { return "fish"; }
    @Override public String namespace() { return "sylphian-fishing"; }

    @Override
    public @Nullable QuestObjective parse(ObjectiveContext ctx) {
        String raw = ctx.string("fish");
        int amount = ctx.integer("amount", 1);
        if (raw == null || raw.isBlank()) {
            ctx.warn("fish objective has no 'fish'; skipping it.");
            return null;
        }
        String fishId = raw.trim();
        if (fishId.equals("*")) fishId = "any";
        return new FishObjective(ctx.idOr("fish:" + fishId.toLowerCase(Locale.ROOT)), fishId, Math.max(1, amount));
    }
}
