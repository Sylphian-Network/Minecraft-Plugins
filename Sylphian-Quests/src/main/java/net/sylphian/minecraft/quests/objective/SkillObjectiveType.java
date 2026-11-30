package net.sylphian.minecraft.quests.objective;

import net.sylphian.minecraft.quests.api.ObjectiveContext;
import net.sylphian.minecraft.quests.api.ObjectiveType;
import net.sylphian.minecraft.quests.api.ObjectiveValidation;
import net.sylphian.minecraft.quests.api.QuestObjective;
import net.sylphian.minecraft.quests.config.Issue;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** Parses {@code type: skill} objectives. */
public final class SkillObjectiveType implements ObjectiveType {

    @Override public String typeId() { return "skill"; }
    @Override public String namespace() { return "sylphian-quests"; }

    @Override
    public @Nullable QuestObjective parse(ObjectiveContext ctx) {
        String skill = ctx.string("skill");
        int level = ctx.integer("level", 1);
        if (skill == null || skill.isBlank()) {
            ctx.warn("skill objective has no 'skill'; skipping it.");
            return null;
        }
        return new SkillObjective(ctx.idOr("skill:" + skill.trim()), skill.trim(), Math.max(1, level));
    }

    @Override
    public List<Issue> validate(QuestObjective objective, ObjectiveValidation validation) {
        if (objective instanceof SkillObjective skill && !validation.skillsPresent()) {
            return List.of(new Issue(Issue.Severity.WARN, validation.where(),
                    "skill objective '" + skill.skillId()
                            + "' can never complete: Sylphian-Skills is not installed"));
        }
        return List.of();
    }
}
