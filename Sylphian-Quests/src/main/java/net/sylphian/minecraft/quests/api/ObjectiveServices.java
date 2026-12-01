package net.sylphian.minecraft.quests.api;

import net.sylphian.minecraft.quests.bridge.SkillsAccess;
import org.jspecify.annotations.Nullable;

/**
 * The optional soft-dep accessors an objective may read while evaluating live
 * progress. Rebuilt whenever the soft deps are re-detected and handed to the
 * evaluator; a field is null when its backing plugin is absent.
 *
 * @param skills skill level access, or null when Sylphian-Skills is not installed
 */
public record ObjectiveServices(@Nullable SkillsAccess skills) {
}
