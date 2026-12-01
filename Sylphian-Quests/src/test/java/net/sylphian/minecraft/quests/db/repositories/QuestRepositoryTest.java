package net.sylphian.minecraft.quests.db.repositories;

import net.sylphian.minecraft.quests.config.FlagEffects;
import net.sylphian.minecraft.quests.db.migrations.Migration001CreateQuestActive;
import net.sylphian.minecraft.quests.db.migrations.Migration002CreateQuestProgress;
import net.sylphian.minecraft.quests.db.migrations.Migration003CreateQuestCompletions;
import net.sylphian.minecraft.quests.db.migrations.Migration004CreateQuestFlags;
import net.sylphian.minecraft.quests.db.migrations.Migration005CreatePendingRewards;
import net.sylphian.minecraft.quests.db.models.PendingReward;
import net.sylphian.minecraft.quests.db.models.PlayerQuestSnapshot;
import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.sqlobject.SqlObjectPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Exercises the real SQL (upserts, atomic completion) against H2 in MariaDB mode. */
class QuestRepositoryTest {

    private static final String QUEST = "blacksmith-iron";

    private final UUID player = UUID.randomUUID();

    private QuestRepository repository;

    @BeforeEach
    void setUp() {
        Jdbi jdbi = Jdbi.create("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MariaDB;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
                .installPlugin(new SqlObjectPlugin());
        jdbi.useHandle(handle -> {
            new Migration001CreateQuestActive().up(handle);
            new Migration002CreateQuestProgress().up(handle);
            new Migration003CreateQuestCompletions().up(handle);
            new Migration004CreateQuestFlags().up(handle);
            new Migration005CreatePendingRewards().up(handle);
        });
        repository = new QuestRepository(jdbi, new DirectExecutorService());
    }

    private PlayerQuestSnapshot load() {
        return repository.load(player).join();
    }

    @Test
    void loadIsEmptyForAPlayerWithNoRows() {
        PlayerQuestSnapshot snapshot = load();

        assertThat(snapshot.startedAt()).isEmpty();
        assertThat(snapshot.progress()).isEmpty();
        assertThat(snapshot.completedAt()).isEmpty();
        assertThat(snapshot.timesCompleted()).isEmpty();
    }

    @Test
    void acceptSeedsActiveRowAndInitialProgress() {
        repository.accept(player, QUEST, Map.of("kill:zombie", 0), FlagEffects.NONE).join();

        PlayerQuestSnapshot snapshot = load();
        assertThat(snapshot.startedAt()).containsKey(QUEST);
        assertThat(snapshot.progress().get(QUEST)).containsEntry("kill:zombie", 0);
    }

    @Test
    void incrementProgressAccumulatesById() {
        repository.accept(player, QUEST, Map.of("kill:zombie", 0), FlagEffects.NONE).join();
        repository.incrementProgress(player, QUEST, "kill:zombie", 1).join();
        repository.incrementProgress(player, QUEST, "kill:zombie", 1).join();

        assertThat(load().progress().get(QUEST)).containsEntry("kill:zombie", 2);
    }

    @Test
    void setProgressOverwritesTheStoredValue() {
        repository.accept(player, QUEST, Map.of("reach:rift1", 0), FlagEffects.NONE).join();
        repository.setProgress(player, QUEST, "reach:rift1", 1).join();

        assertThat(load().progress().get(QUEST)).containsEntry("reach:rift1", 1);
    }

    @Test
    void completeRecordsCompletionAndAtomicallyClearsActiveAndProgress() {
        repository.accept(player, QUEST, Map.of("kill:zombie", 5), FlagEffects.NONE).join();
        repository.complete(player, QUEST, true, FlagEffects.NONE).join();

        PlayerQuestSnapshot snapshot = load();
        assertThat(snapshot.startedAt()).doesNotContainKey(QUEST);
        assertThat(snapshot.progress()).doesNotContainKey(QUEST);
        assertThat(snapshot.completedAt()).containsKey(QUEST);
        assertThat(snapshot.timesCompleted()).containsEntry(QUEST, 1);
    }

    @Test
    void completingARepeatableQuestTwiceIncrementsTimesCompleted() {
        repository.accept(player, QUEST, Map.of(), FlagEffects.NONE).join();
        repository.complete(player, QUEST, false, FlagEffects.NONE).join();
        repository.accept(player, QUEST, Map.of(), FlagEffects.NONE).join();
        repository.complete(player, QUEST, false, FlagEffects.NONE).join();

        assertThat(load().timesCompleted()).containsEntry(QUEST, 2);
    }

    @Test
    void completeQueuesADeliveryAndReturnsEverythingOwed() {
        repository.accept(player, QUEST, Map.of(), FlagEffects.NONE).join();

        List<PendingReward> queued = repository.complete(player, QUEST, true, FlagEffects.NONE).join();

        assertThat(queued).singleElement().satisfies(delivery -> {
            assertThat(delivery.questId()).isEqualTo(QUEST);
            assertThat(delivery.queuedAt()).isPositive();
        });
        assertThat(repository.pendingRewards(player).join()).isEqualTo(queued);
    }

    @Test
    void aQuestWithNoRewardsQueuesNothing() {
        repository.accept(player, QUEST, Map.of(), FlagEffects.NONE).join();

        assertThat(repository.complete(player, QUEST, false, FlagEffects.NONE).join()).isEmpty();
        assertThat(repository.pendingRewards(player).join()).isEmpty();
    }

    @Test
    void anUndeliveredQueueSurvivesAndAccumulatesUntilCleared() {
        repository.accept(player, QUEST, Map.of(), FlagEffects.NONE).join();
        repository.complete(player, QUEST, true, FlagEffects.NONE).join();
        repository.accept(player, "second-quest", Map.of(), FlagEffects.NONE).join();
        List<PendingReward> queued = repository.complete(player, "second-quest", true, FlagEffects.NONE).join();

        assertThat(queued).hasSize(2);
        assertThat(queued).extracting(PendingReward::questId).containsExactly(QUEST, "second-quest");

        repository.clearPendingReward(player, queued.getFirst().deliveryId()).join();

        assertThat(repository.pendingRewards(player).join())
                .extracting(PendingReward::questId).containsExactly("second-quest");
    }

    @Test
    void aQueuedDeliveryIsScopedToItsOwnPlayer() {
        UUID other = UUID.randomUUID();
        repository.complete(player, QUEST, true, FlagEffects.NONE).join();

        assertThat(repository.pendingRewards(other).join()).isEmpty();
    }

    @Test
    void setFlagPersistsAndUpsertsOnLoad() {
        repository.setFlag(player, "chose_path", "mining").join();
        assertThat(load().flags()).containsEntry("chose_path", "mining");

        repository.setFlag(player, "chose_path", "logging").join();
        assertThat(load().flags()).containsEntry("chose_path", "logging");
    }

    @Test
    void resetClearsActiveProgressCompletionAndQueuedRewards() {
        repository.accept(player, QUEST, Map.of("kill:zombie", 3), FlagEffects.NONE).join();
        repository.complete(player, QUEST, true, FlagEffects.NONE).join();

        repository.reset(player, QUEST, List.of()).join();

        PlayerQuestSnapshot snapshot = load();
        assertThat(snapshot.startedAt()).doesNotContainKey(QUEST);
        assertThat(snapshot.completedAt()).doesNotContainKey(QUEST);
        assertThat(snapshot.timesCompleted()).doesNotContainKey(QUEST);
        assertThat(repository.pendingRewards(player).join()).isEmpty();
    }

    @Test
    void acceptWritesItsFlagsInTheSameTransaction() {
        repository.accept(player, QUEST, Map.of(),
                new FlagEffects(Map.of("briefed", "true"), List.of(), Map.of())).join();

        assertThat(load().flags()).containsEntry("briefed", "true");
    }

    @Test
    void completeWritesItsFlagsInTheSameTransaction() {
        repository.accept(player, QUEST, Map.of(), FlagEffects.NONE).join();
        repository.complete(player, QUEST, false,
                new FlagEffects(Map.of("path", "mercy"), List.of(), Map.of())).join();

        assertThat(load().flags()).containsEntry("path", "mercy");
    }

    @Test
    void clearingRemovesTheRowRatherThanStoringFalse() {
        repository.setFlag(player, "path", "mercy").join();

        repository.clearFlag(player, "path").join();

        assertThat(load().flags()).doesNotContainKey("path");
    }

    @Test
    void aCounterStartsFromZeroWhenTheFlagIsAbsent() {
        repository.applyFlags(player, new FlagEffects(Map.of(), List.of(), Map.of("tally", 3L))).join();

        assertThat(load().flags()).containsEntry("tally", "3");
    }

    @Test
    void aCounterAccumulatesAcrossCalls() {
        FlagEffects add = new FlagEffects(Map.of(), List.of(), Map.of("tally", 2L));
        repository.applyFlags(player, add).join();
        repository.applyFlags(player, add).join();
        repository.applyFlags(player, add).join();

        assertThat(load().flags()).containsEntry("tally", "6");
    }

    @Test
    void aCounterTreatsAnUnparseableStoredValueAsZero() {
        repository.setFlag(player, "tally", "corrupt").join();

        repository.applyFlags(player, new FlagEffects(Map.of(), List.of(), Map.of("tally", 5L))).join();

        assertThat(load().flags()).containsEntry("tally", "5");
    }

    @Test
    void resetClearsTheFlagKeysItIsGiven() {
        repository.setFlag(player, "path", "mercy").join();
        repository.setFlag(player, "unrelated", "keep").join();
        repository.accept(player, QUEST, Map.of(), FlagEffects.NONE).join();

        repository.reset(player, QUEST, List.of("path")).join();

        assertThat(load().flags()).doesNotContainKey("path").containsEntry("unrelated", "keep");
    }

    /** Runs tasks on the calling thread so futures complete synchronously. */
    private static final class DirectExecutorService extends AbstractExecutorService {
        @Override public void execute(Runnable command) { command.run(); }
        @Override public void shutdown() { }
        @Override public List<Runnable> shutdownNow() { return List.of(); }
        @Override public boolean isShutdown() { return false; }
        @Override public boolean isTerminated() { return false; }
        @Override public boolean awaitTermination(long timeout, TimeUnit unit) { return false; }
    }
}
