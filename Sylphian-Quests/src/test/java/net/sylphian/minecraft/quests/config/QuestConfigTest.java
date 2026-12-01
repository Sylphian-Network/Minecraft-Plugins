package net.sylphian.minecraft.quests.config;

import net.sylphian.minecraft.quests.api.QuestObjective;
import org.junit.jupiter.api.Test;

import static net.sylphian.minecraft.quests.QuestFixtures.parse;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Objective id derivation. An objective id is the key stored progress hangs off, so a change
 * in how one is derived orphans live rows.
 */
class QuestConfigTest {

    @Test
    void objectiveIdDefaultsToTypeAndTarget() {
        QuestConfig config = parse("""
                quests:
                  test:
                    giver-npc: banker
                    objectives:
                      - { type: reach, dimension: rift1 }
                """);

        QuestObjective objective = config.quests().get("test").objectives().get(0);
        assertThat(objective.id()).isEqualTo("reach:rift1");
    }

    @Test
    void explicitObjectiveIdOverridesTheDerivedOne() {
        QuestConfig config = parse("""
                quests:
                  test:
                    giver-npc: banker
                    objectives:
                      - { type: reach, dimension: rift1, id: "visit-the-rift" }
                """);

        QuestObjective objective = config.quests().get("test").objectives().get(0);
        assertThat(objective.id()).isEqualTo("visit-the-rift");
    }

    @Test
    void duplicateDerivedIdsAreSkippedRatherThanCollide() {
        QuestConfig config = parse("""
                quests:
                  test:
                    giver-npc: banker
                    objectives:
                      - { type: reach, dimension: rift1 }
                      - { type: reach, dimension: rift1 }
                """);

        assertThat(config.quests().get("test").objectives()).hasSize(1);
    }

    @Test
    void reorderingObjectivesInConfigDoesNotChangeTheirIds() {
        QuestConfig first = parse("""
                quests:
                  test:
                    giver-npc: banker
                    objectives:
                      - { type: reach, dimension: rift1 }
                      - { type: collect, item: "sylphian-mining:iron_ore_chunk", amount: 10 }
                """);
        QuestConfig reordered = parse("""
                quests:
                  test:
                    giver-npc: banker
                    objectives:
                      - { type: collect, item: "sylphian-mining:iron_ore_chunk", amount: 10 }
                      - { type: reach, dimension: rift1 }
                """);

        assertThat(first.quests().get("test").objectives().get(0).id())
                .isEqualTo(reordered.quests().get("test").objectives().get(1).id());
        assertThat(first.quests().get("test").objectives().get(1).id())
                .isEqualTo(reordered.quests().get("test").objectives().get(0).id());
    }

    @Test
    void anObjectiveIdTooLongForItsColumnIsSkipped() {
        QuestConfig config = parse("""
                quests:
                  test:
                    giver-npc: banker
                    objectives:
                      - { type: reach, dimension: rift1, id: "%s" }
                """.formatted("o".repeat(129)));

        assertThat(config.quests()).isEmpty();
    }

    @Test
    void collectObjectiveWithAnIllegalNamespaceIsSkippedAtParseTime() {
        // an uppercase namespace would throw out of NamespacedKey while rendering the offer dialog
        QuestConfig config = parse("""
                quests:
                  test:
                    giver-npc: banker
                    objectives:
                      - { type: collect, item: "Sylphian-Mining:iron_ore_chunk", amount: 2 }
                """);

        assertThat(config.quests()).isEmpty();
    }
}
