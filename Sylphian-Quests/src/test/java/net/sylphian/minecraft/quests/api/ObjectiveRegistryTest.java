package net.sylphian.minecraft.quests.api;

import net.sylphian.minecraft.quests.config.Issue;
import net.sylphian.minecraft.quests.config.QuestConfig;
import net.sylphian.minecraft.quests.config.QuestContentValidator;
import net.sylphian.minecraft.quests.objective.CollectObjective;
import net.sylphian.minecraft.quests.objective.CollectObjectiveType;
import net.sylphian.minecraft.quests.objective.UnresolvedObjective;
import net.sylphian.minecraft.quests.service.QuestGraph;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static net.sylphian.minecraft.quests.QuestFixtures.parse;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies the objective-type SPI seam: a contributed kind is parsed through the
 * registry, and an unregistered kind degrades to a never-completing placeholder that
 * re-resolves once the kind is registered again.
 *
 * <p>{@link QuestObjectiveRegistry} is static and process-wide, so these mutate shared state
 * and must not run beside anything that parses content.</p>
 */
@Execution(ExecutionMode.SAME_THREAD)
class ObjectiveRegistryTest {

    @AfterEach
    void dropContributedKinds() {
        QuestObjectiveRegistry.unregister("test-module");
    }

    private static final String QUEST = """
            quests:
              test:
                giver-npc: guide
                objectives:
                  - { type: fetch, target: acorn, amount: 3 }
            """;

    @Test
    void builtinKindsAreAlwaysRegistered() {
        assertThat(QuestObjectiveRegistry.get("collect")).isPresent();
        assertThat(QuestObjectiveRegistry.get("kill")).isPresent();
        assertThat(QuestObjectiveRegistry.get("reach")).isPresent();
        assertThat(QuestObjectiveRegistry.get("skill")).isPresent();
    }

    @Test
    void aContributedKindIsParsedThroughTheRegistry() {
        QuestObjectiveRegistry.register(new FetchType());

        QuestObjective objective = parse(QUEST).quests().get("test").objectives().get(0);
        assertThat(objective).isInstanceOf(FetchObjective.class);
        assertThat(objective.typeId()).isEqualTo("fetch");
        assertThat(objective.requiredCount()).isEqualTo(3);
    }

    @Test
    void anUnregisteredKindBecomesAnUnresolvedPlaceholder() {
        QuestObjective objective = parse(QUEST).quests().get("test").objectives().get(0);
        assertThat(objective).isInstanceOf(UnresolvedObjective.class);
        assertThat(objective.typeId()).isEqualTo("fetch");
        assertThat(objective.eventTracked()).isFalse();
    }

    @Test
    void anUnregisteredKindParsesSilently() {
        List<LogRecord> logged = new ArrayList<>();
        parse(QUEST, capturingLogger(logged));

        assertThat(logged).isEmpty();
    }

    @Test
    void aStillUnresolvedKindIsReportedByTheValidator() {
        QuestConfig config = parse(QUEST);

        List<Issue> issues = QuestContentValidator.validate(
                config, new QuestGraph(config), Set.of("guide"), item -> true, true, List.of(), List.of());

        assertThat(issues).anySatisfy(issue -> {
            assertThat(issue.severity()).isEqualTo(Issue.Severity.WARN);
            assertThat(issue.message()).contains("objective type 'fetch'", "no registered handler");
        });
    }

    @Test
    void unregisterNeverRemovesBuiltins() {
        QuestObjectiveRegistry.unregister("sylphian-quests");
        assertThat(QuestObjectiveRegistry.get("collect")).get().isInstanceOf(CollectObjectiveType.class);
        assertThat(parse("""
                quests:
                  t:
                    giver-npc: guide
                    objectives:
                      - { type: collect, item: "sylphian:acorn", amount: 2 }
                """).quests().get("t").objectives().get(0)).isInstanceOf(CollectObjective.class);
    }

    private static Logger capturingLogger(List<LogRecord> sink) {
        Logger logger = Logger.getLogger("objective-registry-test-" + UUID.randomUUID());
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override public void publish(LogRecord record) {
                sink.add(record);
            }

            @Override public void flush() {
            }

            @Override public void close() {
            }
        });
        return logger;
    }

    private record FetchObjective(String id, int amount) implements QuestObjective {
        @Override public String typeId() { return "fetch"; }
        @Override public boolean eventTracked() { return true; }
        @Override public int requiredCount() { return amount; }
        @Override public int current(Player player, int stored, ObjectiveServices services) { return stored; }
        @Override public String label(Player player) { return "Fetch " + amount; }
    }

    private static final class FetchType implements ObjectiveType {
        @Override public String typeId() { return "fetch"; }
        @Override public String namespace() { return "test-module"; }

        @Override
        public @Nullable QuestObjective parse(ObjectiveContext ctx) {
            String target = ctx.string("target");
            if (target == null) return null;
            return new FetchObjective(ctx.idOr("fetch:" + target), ctx.integer("amount", 1));
        }
    }
}
