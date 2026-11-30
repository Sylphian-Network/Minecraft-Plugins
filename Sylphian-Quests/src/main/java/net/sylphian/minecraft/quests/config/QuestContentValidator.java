package net.sylphian.minecraft.quests.config;

import net.sylphian.minecraft.quests.api.ObjectiveType;
import net.sylphian.minecraft.quests.api.ObjectiveValidation;
import net.sylphian.minecraft.quests.api.QuestObjective;
import net.sylphian.minecraft.quests.api.QuestObjectiveRegistry;
import net.sylphian.minecraft.quests.objective.UnresolvedObjective;
import net.sylphian.minecraft.quests.service.QuestConditions;
import net.sylphian.minecraft.quests.service.QuestGraph;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Aggregates cross-reference and structural problems in a loaded {@link QuestConfig}
 * into a single list. Catches unknown giver NPCs, dangling {@code requires} and
 * questline references, dependency cycles, unreferenced quests, and reward/objective
 * targets whose backing plugin is absent. Every environment input (known NPC ids, an
 * item-existence predicate, soft-dep presence) is passed in rather than looked up.
 */
public final class QuestContentValidator {

    private QuestContentValidator() {
    }

    /**
     * @param config        the parsed quest config
     * @param graph         the availability graph, used for cycle detection
     * @param knownNpcIds   every defined NPC id (from Sylphian-NPCs)
     * @param knownItem     item-existence check, or null when Sylphian-Items is absent
     * @param skillsPresent whether Sylphian-Skills is installed
     * @param duplicates    duplicate ids reported by {@link ContentLoader}
     * @param rejections    ids {@link ContentLoader} dropped as unusable
     * @return every finding, ERRORs and WARNs, in discovery order
     */
    public static List<Issue> validate(
            QuestConfig config, QuestGraph graph, Set<String> knownNpcIds,
            Predicate<String> knownItem, boolean skillsPresent,
            List<ContentLoader.Duplicate> duplicates, List<ContentLoader.Rejection> rejections) {
        List<Issue> issues = new ArrayList<>();

        for (ContentLoader.Rejection rejection : rejections) {
            issues.add(new Issue(Issue.Severity.ERROR, rejection.kind() + " '" + rejection.id() + "'",
                    "dropped from " + rejection.file() + ": " + rejection.reason()));
        }

        for (ContentLoader.Duplicate duplicate : duplicates) {
            issues.add(new Issue(Issue.Severity.WARN, duplicate.kind() + " '" + duplicate.id() + "'",
                    "defined in both " + duplicate.firstFile() + " and " + duplicate.secondFile()
                            + "; the first is used"));
        }

        Set<String> questlineStepIds = new HashSet<>();
        Set<String> referencedByRequires = new HashSet<>();
        Set<String> flagReads = new LinkedHashSet<>();
        Set<String> flagWrites = new LinkedHashSet<>();

        for (QuestDefinition quest : config.quests().values()) {
            String where = "quest '" + quest.id() + "'";
            if (!knownNpcIds.contains(quest.giverNpc())) {
                issues.add(new Issue(Issue.Severity.ERROR, where,
                        "giver-npc '" + quest.giverNpc() + "' is not a defined NPC"));
            }
            for (String required : quest.requires()) {
                if (required.indexOf(':') >= 0) {
                    checkCondition(config, required, "requires", issues, where, flagReads);
                    referencedByRequires.addAll(QuestConditions.completionDependencies(required));
                    continue;
                }
                referencedByRequires.add(required);
                if (!config.quests().containsKey(required)) {
                    issues.add(new Issue(Issue.Severity.ERROR, where,
                            "requires unknown quest '" + required + "'"));
                }
            }
            validateObjectives(quest, knownItem, skillsPresent, issues, where);
            validateRewards(quest, knownItem, skillsPresent, issues, where);
            validateGates(config, quest, issues, where, flagReads);
            validateFlagWrites(config, quest, issues, where, flagWrites);
        }

        for (QuestlineDefinition line : config.questlines().values()) {
            String where = "questline '" + line.id() + "'";
            for (QuestlineStep step : line.steps().values()) {
                for (StepBranch branch : step.next()) {
                    checkCondition(config, branch.condition(),
                            "step '" + step.questId() + "' branch to '" + branch.to() + "'",
                            issues, where, flagReads);
                }
            }
        }

        validateFlagRegistry(config, issues, flagReads, flagWrites);

        for (QuestlineDefinition line : config.questlines().values()) {
            String where = "questline '" + line.id() + "'";
            for (String required : line.requires()) {
                if (!config.questlines().containsKey(required)) {
                    issues.add(new Issue(Issue.Severity.ERROR, where,
                            "requires unknown questline '" + required + "'"));
                }
            }
            for (String questId : line.steps().keySet()) {
                questlineStepIds.add(questId);
                if (!config.quests().containsKey(questId)) {
                    issues.add(new Issue(Issue.Severity.ERROR, where,
                            "step references unknown quest '" + questId + "'"));
                }
            }
        }

        for (String cycle : graph.detectCycles()) {
            issues.add(new Issue(Issue.Severity.ERROR, "dependency cycle", cycle));
        }

        for (QuestDefinition quest : config.quests().values()) {
            boolean chained = questlineStepIds.contains(quest.id())
                    || !quest.requires().isEmpty()
                    || referencedByRequires.contains(quest.id());
            if (!chained) {
                issues.add(new Issue(Issue.Severity.WARN, "quest '" + quest.id() + "'",
                        "is not part of any questline or requires chain (offered on its own)"));
            }
        }
        return issues;
    }

    /**
     * Checks one condition expression: that it parses, that every flag it reads is declared and
     * compared against a legal value, and that it does not lean on a bare {@code !=}.
     */
    private static void checkCondition(QuestConfig config, @Nullable String condition, String what,
                                       List<Issue> issues, String where, Set<String> flagReads) {
        if (condition == null || condition.isBlank()) return;

        String syntax = QuestConditions.syntaxError(condition);
        if (syntax != null) {
            issues.add(new Issue(Issue.Severity.ERROR, where,
                    what + " condition '" + condition + "' is malformed: " + syntax));
            return;
        }

        if (QuestConditions.usesInequality(condition)) {
            issues.add(new Issue(Issue.Severity.WARN, where,
                    what + " condition '" + condition + "' uses '!=', which never matches an unset flag, so a "
                            + "player who has not made the choice falls outside it. Write each branch explicitly "
                            + "(flag:key=a, flag:key=b) rather than using '!=' as an else."));
        }

        for (QuestConditions.FlagRead read : QuestConditions.flagReads(condition)) {
            flagReads.add(read.key());
            FlagDefinition declared = config.flags().get(read.key());
            if (declared == null) {
                issues.add(new Issue(Issue.Severity.ERROR, where,
                        what + " reads undeclared flag '" + read.key() + "'; add it to a 'flags:' block"));
                continue;
            }
            if (read.numeric() && !declared.isNumeric()) {
                issues.add(new Issue(Issue.Severity.ERROR, where,
                        what + " compares flag '" + read.key() + "' with '" + read.operator()
                                + "', but it is declared as " + declared.typeToken() + ", not number"));
                continue;
            }
            if (read.isPresenceTest() || read.numeric()) continue;
            String bad = declared.rejectValue(read.value());
            if (bad != null) {
                issues.add(new Issue(Issue.Severity.ERROR, where,
                        what + " compares flag '" + read.key() + "' against a value that cannot occur: " + bad));
            }
        }
    }

    /** Checks the objective and reward gates on one quest, plus the guards those gates need. */
    private static void validateGates(QuestConfig config, QuestDefinition quest,
                                      List<Issue> issues, String where, Set<String> flagReads) {
        for (QuestObjective objective : quest.objectives()) {
            checkCondition(config, quest.conditionFor(objective.id()),
                    "objective '" + objective.id() + "'", issues, where, flagReads);
        }

        boolean anyUnconditional = quest.objectives().stream()
                .anyMatch(objective -> quest.conditionFor(objective.id()) == null);
        if (!anyUnconditional) {
            issues.add(new Issue(Issue.Severity.ERROR, where,
                    "every objective is conditional, so a player for whom none apply can turn the quest in "
                            + "immediately with nothing to do; leave at least one objective ungated"));
        }

        for (QuestRewardEntry entry : quest.rewards()) {
            if (!entry.isConditional()) continue;
            checkCondition(config, entry.condition(), "reward", issues, where, flagReads);
            if (entry.label() == null) {
                issues.add(new Issue(Issue.Severity.ERROR, where,
                        "reward gated on '" + entry.condition() + "' has no 'if-label'; the offer screen needs "
                                + "author-written prose for it rather than showing the condition to players"));
            }
        }
    }

    /** Checks every flag a quest writes is declared, and that its written values are legal. */
    private static void validateFlagWrites(QuestConfig config, QuestDefinition quest,
                                           List<Issue> issues, String where, Set<String> flagWrites) {
        record Write(String when, FlagEffects effects) {}
        for (Write write : List.of(new Write("accept", quest.onAccept()), new Write("complete", quest.onComplete()))) {
            for (String key : write.effects().keys()) {
                flagWrites.add(key);
                if (!config.flags().containsKey(key)) {
                    issues.add(new Issue(Issue.Severity.ERROR, where,
                            "writes undeclared flag '" + key + "' on " + write.when()
                                    + "; add it to a 'flags:' block"));
                }
            }
            FlagEffects effects = write.effects();
            effects.set().forEach((key, value) -> {
                FlagDefinition declared = config.flags().get(key);
                if (declared == null) return;
                String bad = declared.rejectValue(value);
                if (bad != null) {
                    issues.add(new Issue(Issue.Severity.ERROR, where,
                            "sets flag '" + key + "' on " + write.when() + " to a value it cannot hold: " + bad));
                }
            });
            effects.add().keySet().forEach(key -> {
                FlagDefinition declared = config.flags().get(key);
                if (declared != null && !declared.isNumeric()) {
                    issues.add(new Issue(Issue.Severity.ERROR, where,
                            "increments flag '" + key + "' on " + write.when() + ", but it is declared as "
                                    + declared.typeToken() + ", not number"));
                }
            });
        }

        if (quest.repeatable() && !quest.onComplete().set().isEmpty()) {
            issues.add(new Issue(Issue.Severity.WARN, where,
                    "is repeatable and sets flags on completion, so every run overwrites them; "
                            + "'add-flags-on-complete' is usually meant for a tally"));
        }
    }

    /** Reports declared flags that no quest writes, and declared flags no condition reads. */
    private static void validateFlagRegistry(QuestConfig config, List<Issue> issues,
                                             Set<String> reads, Set<String> writes) {
        for (FlagDefinition flag : config.flags().values()) {
            String where = "flag '" + flag.key() + "'";
            if (flag.writtenBy() == FlagDefinition.Writer.QUEST && !writes.contains(flag.key())) {
                issues.add(new Issue(Issue.Severity.WARN, where,
                        "is declared as written by a quest, but no quest writes it"));
            }
            if (!reads.contains(flag.key())) {
                issues.add(new Issue(Issue.Severity.WARN, where,
                        "is declared but never read by any condition"));
            }
        }
    }

    private static void validateObjectives(
            QuestDefinition quest, Predicate<String> knownItem, boolean skillsPresent,
            List<Issue> issues, String where) {
        ObjectiveValidation validation = new ObjectiveValidation(where, skillsPresent, knownItem);
        for (QuestObjective objective : quest.objectives()) {
            if (objective instanceof UnresolvedObjective unresolved) {
                issues.add(new Issue(Issue.Severity.WARN, where,
                        "objective type '" + unresolved.typeId()
                                + "' has no registered handler; its contributing plugin may be absent"));
                continue;
            }
            ObjectiveType type = QuestObjectiveRegistry.get(objective.typeId()).orElse(null);
            if (type != null) {
                issues.addAll(type.validate(objective, validation));
            }
        }
    }

    private static void validateRewards(
            QuestDefinition quest, Predicate<String> knownItem, boolean skillsPresent,
            List<Issue> issues, String where) {
        for (QuestRewardEntry entry : quest.rewards()) {
            switch (entry.reward()) {
                case QuestReward.ItemReward item -> {
                    if (knownItem != null && !knownItem.test(item.itemId())) {
                        issues.add(new Issue(Issue.Severity.WARN, where,
                                "item reward '" + item.itemId() + "' is not a registered item"));
                    }
                }
                case QuestReward.SkillXpReward xp -> {
                    if (!skillsPresent) {
                        issues.add(new Issue(Issue.Severity.WARN, where,
                                "skill-xp reward '" + xp.skillId()
                                        + "' is skipped: Sylphian-Skills is not installed"));
                    }
                }
                default -> {
                }
            }
        }
    }
}
