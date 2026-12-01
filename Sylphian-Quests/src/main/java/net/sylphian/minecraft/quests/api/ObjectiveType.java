package net.sylphian.minecraft.quests.api;

import net.sylphian.minecraft.quests.config.Issue;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * A registered objective kind: knows how to parse its YAML into a {@link QuestObjective}
 * and, optionally, how to validate one. The four built-in kinds
 * ({@code collect}/{@code kill}/{@code reach}/{@code skill}) are registered by the engine;
 * content modules contribute more (e.g. {@code gather}) through
 * {@link QuestObjectiveRegistry}.
 */
public interface ObjectiveType {

    /** @return the YAML {@code type:} token this parses, e.g. {@code "gather"} */
    String typeId();

    /**
     * The owning module's registry namespace, e.g. {@code "sylphian-gathering"}; the
     * built-in kinds use {@code "sylphian-quests"}. Used to bulk-unregister a module's
     * kinds on disable.
     *
     * @return the owning namespace
     */
    String namespace();

    /**
     * Parses one objective. Returns null (after logging via {@link ObjectiveContext#warn})
     * when the entry is invalid, so the loader skips it rather than aborting the quest.
     *
     * @param ctx the objective's raw map and surrounding context
     * @return the parsed objective, or null to skip it
     */
    @Nullable QuestObjective parse(ObjectiveContext ctx);

    /**
     * Reports content problems for an already-parsed objective (e.g. an item that no
     * provider backs, or a skill objective that can never complete). Default: none.
     *
     * @param objective the parsed objective
     * @param validation the validation environment
     * @return findings, empty when the objective is clean
     */
    default List<Issue> validate(QuestObjective objective, ObjectiveValidation validation) {
        return List.of();
    }
}
