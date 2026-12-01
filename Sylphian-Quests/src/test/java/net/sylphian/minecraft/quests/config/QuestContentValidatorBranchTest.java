package net.sylphian.minecraft.quests.config;

import net.sylphian.minecraft.quests.QuestFixtures;
import net.sylphian.minecraft.quests.service.QuestGraph;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Covers Q-06: a questline step's {@code next[].if} is parsed by the same grammar as every
 * other condition, so an unknown prefix or a typo surfaces as a validator ERROR instead of a
 * branch that silently never opens.
 */
class QuestContentValidatorBranchTest {

    private static final String QUESTS = """
            quests:
              first:
                giver-npc: guide
                objectives:
                  - { type: collect, item: "sylphian:acorn", amount: 1 }
              second:
                giver-npc: guide
                objectives:
                  - { type: collect, item: "sylphian:acorn", amount: 1 }
            """;

    private static List<Issue> validate(String questlines) {
        QuestConfig config = QuestFixtures.parse(questlines + QUESTS);
        return QuestContentValidator.validate(
                config, new QuestGraph(config), Set.of("guide"), item -> true, true, List.of(), List.of());
    }

    @Test
    void anUnknownBranchConditionPrefixIsAnError() {
        List<Issue> issues = validate("""
                questlines:
                  intro:
                    steps:
                      first:
                        next:
                          - { to: second, if: "flags:oops" }
                      second:
                        next: []
                """);

        assertThat(issues).anySatisfy(issue -> {
            assertThat(issue.severity()).isEqualTo(Issue.Severity.ERROR);
            assertThat(issue.message()).contains("flags:oops", "malformed", "unknown condition prefix 'flags'");
        });
    }

    @Test
    void everyPrefixTheDialogueBridgeAcceptsAlsoValidatesOnABranch() {
        List<Issue> issues = validate("""
                questlines:
                  intro:
                    steps:
                      first:
                        next:
                          - { to: second, if: "permission:sylphian.vip" }
                      second:
                        next: []
                """);

        assertThat(issues).noneMatch(issue -> issue.message().contains("malformed"));
    }
}
