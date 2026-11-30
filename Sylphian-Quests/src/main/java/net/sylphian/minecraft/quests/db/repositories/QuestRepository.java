package net.sylphian.minecraft.quests.db.repositories;

import net.sylphian.minecraft.quests.config.FlagEffects;
import net.sylphian.minecraft.quests.db.api.IQuestRepository;
import net.sylphian.minecraft.quests.db.dao.QuestDao;
import net.sylphian.minecraft.quests.db.models.PendingReward;
import net.sylphian.minecraft.quests.db.models.PlayerQuestSnapshot;
import org.jdbi.v3.core.Jdbi;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.function.Supplier;

/**
 * JDBI-backed quest persistence. Every operation runs on the shared database executor
 * so it never blocks the main server thread.
 *
 * <p>All operations for a given player are serialized into a per-UUID chain, so they
 * execute in submission order rather than racing across the executor's threads.</p>
 */
public class QuestRepository implements IQuestRepository {

    private final Jdbi jdbi;
    private final ExecutorService executor;
    private final ConcurrentHashMap<UUID, CompletableFuture<Void>> chains = new ConcurrentHashMap<>();

    public QuestRepository(Jdbi jdbi, ExecutorService executor) {
        this.jdbi = jdbi;
        this.executor = executor;
    }

    /** Runs {@code work} on the executor after the player's prior operations, preserving order. */
    private <T> CompletableFuture<T> sequence(UUID uuid, Supplier<T> work) {
        // an absolute-value write (seeding progress on accept) landing after a concurrent delta
        // write (a kill increment) would clobber it, losing progress until a relog
        CompletableFuture<T> result = new CompletableFuture<>();
        CompletableFuture<Void> tail = chains.compute(uuid, (id, prior) -> {
            CompletableFuture<Void> base = prior == null ? CompletableFuture.completedFuture(null) : prior;
            return base.handle((v, e) -> null).thenRunAsync(() -> {
                try {
                    result.complete(work.get());
                } catch (Throwable t) {
                    result.completeExceptionally(t);
                }
            }, executor);
        });
        tail.whenComplete((v, e) -> chains.remove(uuid, tail));
        return result;
    }

    private CompletableFuture<Void> sequenceRun(UUID uuid, Runnable work) {
        return sequence(uuid, () -> {
            work.run();
            return null;
        });
    }

    @Override
    public CompletableFuture<PlayerQuestSnapshot> load(UUID uuid) {
        String id = uuid.toString();
        return sequence(uuid, () -> jdbi.inTransaction(handle -> {
            QuestDao dao = handle.attach(QuestDao.class);

            Map<String, Long> startedAt = new HashMap<>();
            for (QuestDao.ActiveRow row : dao.findActive(id)) {
                startedAt.put(row.questId(), row.startedAt());
            }

            Map<String, Map<String, Integer>> progress = new HashMap<>();
            for (QuestDao.ProgressRow row : dao.findProgress(id)) {
                progress.computeIfAbsent(row.questId(), q -> new HashMap<>())
                        .put(row.objectiveId(), row.progress());
            }

            Map<String, Long> completedAt = new HashMap<>();
            Map<String, Integer> timesCompleted = new HashMap<>();
            for (QuestDao.CompletionRow row : dao.findCompletions(id)) {
                completedAt.put(row.questId(), row.completedAt());
                timesCompleted.put(row.questId(), row.timesCompleted());
            }

            Map<String, String> flags = new HashMap<>();
            for (QuestDao.FlagRow row : dao.findFlags(id)) {
                flags.put(row.flagKey(), row.flagValue());
            }

            return new PlayerQuestSnapshot(startedAt, progress, completedAt, timesCompleted, flags);
        }));
    }

    @Override
    public CompletableFuture<Void> setFlag(UUID uuid, String key, String value) {
        String id = uuid.toString();
        return sequenceRun(uuid, () ->
                jdbi.useExtension(QuestDao.class, dao -> dao.upsertFlag(id, key, value)));
    }

    @Override
    public CompletableFuture<Void> clearFlag(UUID uuid, String key) {
        String id = uuid.toString();
        return sequenceRun(uuid, () ->
                jdbi.useExtension(QuestDao.class, dao -> dao.deleteFlag(id, key)));
    }

    @Override
    public CompletableFuture<Void> applyFlags(UUID uuid, FlagEffects flags) {
        String id = uuid.toString();
        return sequenceRun(uuid, () -> jdbi.useTransaction(handle ->
                applyFlags(handle.attach(QuestDao.class), id, flags)));
    }

    @Override
    public CompletableFuture<Void> accept(UUID uuid, String questId,
                                          Map<String, Integer> initialProgress, FlagEffects flags) {
        String id = uuid.toString();
        long now = Instant.now().getEpochSecond();
        return sequenceRun(uuid, () -> jdbi.useTransaction(handle -> {
            QuestDao dao = handle.attach(QuestDao.class);
            dao.insertActive(id, questId, now);
            for (Map.Entry<String, Integer> entry : initialProgress.entrySet()) {
                dao.setProgress(id, questId, entry.getKey(), entry.getValue());
            }
            applyFlags(dao, id, flags);
        }));
    }

    /** Applies flag changes on an open handle, committing them with the quest state that earned them. */
    private static void applyFlags(QuestDao dao, String id, FlagEffects flags) {
        if (flags.isEmpty()) return;
        for (Map.Entry<String, String> entry : flags.set().entrySet()) {
            dao.upsertFlag(id, entry.getKey(), entry.getValue());
        }
        for (String key : flags.clear()) {
            dao.deleteFlag(id, key);
        }
        // read-modify-write rather than SQL arithmetic: the column is a VARCHAR shared with
        // categorical flags. Safe because sequence() serializes the player and this is one transaction
        for (Map.Entry<String, Long> entry : flags.add().entrySet()) {
            long current = dao.findFlag(id, entry.getKey()).map(QuestRepository::asLong).orElse(0L);
            dao.upsertFlag(id, entry.getKey(), Long.toString(current + entry.getValue()));
        }
    }

    /** Reads a stored counter, treating anything non-numeric as zero. */
    private static long asLong(String raw) {
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    @Override
    public CompletableFuture<Void> incrementProgress(UUID uuid, String questId, String objectiveId, int delta) {
        String id = uuid.toString();
        return sequenceRun(uuid, () ->
                jdbi.useExtension(QuestDao.class, dao -> dao.incrementProgress(id, questId, objectiveId, delta)));
    }

    @Override
    public CompletableFuture<Void> setProgress(UUID uuid, String questId, String objectiveId, int value) {
        String id = uuid.toString();
        return sequenceRun(uuid, () ->
                jdbi.useExtension(QuestDao.class, dao -> dao.setProgress(id, questId, objectiveId, value)));
    }

    @Override
    public CompletableFuture<List<PendingReward>> complete(UUID uuid, String questId,
                                                           boolean queueRewards, FlagEffects flags) {
        String id = uuid.toString();
        long now = Instant.now().getEpochSecond();
        String deliveryId = UUID.randomUUID().toString();
        return sequence(uuid, () -> jdbi.inTransaction(handle -> {
            QuestDao dao = handle.attach(QuestDao.class);
            dao.upsertCompletion(id, questId, now);
            dao.deleteActive(id, questId);
            dao.deleteProgress(id, questId);
            // before the rewards are queued: a reward gated on a flag this completion sets must
            // see it, and delivery reads the flags back out of the player's state
            applyFlags(dao, id, flags);
            if (queueRewards) {
                dao.insertPendingReward(deliveryId, id, questId, now);
            }
            return queued(dao, id);
        }));
    }

    @Override
    public CompletableFuture<List<PendingReward>> pendingRewards(UUID uuid) {
        String id = uuid.toString();
        return sequence(uuid, () -> jdbi.withExtension(QuestDao.class, dao -> queued(dao, id)));
    }

    @Override
    public CompletableFuture<Void> clearPendingReward(UUID uuid, String deliveryId) {
        return sequenceRun(uuid, () ->
                jdbi.useExtension(QuestDao.class, dao -> dao.deletePendingReward(deliveryId)));
    }

    private static List<PendingReward> queued(QuestDao dao, String id) {
        return dao.findPendingRewards(id).stream()
                .map(row -> new PendingReward(row.deliveryId(), row.questId(), row.queuedAt()))
                .toList();
    }

    @Override
    public CompletableFuture<Void> reset(UUID uuid, String questId, Collection<String> flagKeys) {
        String id = uuid.toString();
        return sequenceRun(uuid, () -> jdbi.useTransaction(handle -> {
            QuestDao dao = handle.attach(QuestDao.class);
            dao.deleteActive(id, questId);
            dao.deleteProgress(id, questId);
            dao.deleteCompletion(id, questId);
            dao.deletePendingRewards(id, questId);
            for (String key : flagKeys) {
                dao.deleteFlag(id, key);
            }
        }));
    }

    @Override
    public CompletableFuture<Void> abandon(UUID uuid, String questId) {
        String id = uuid.toString();
        return sequenceRun(uuid, () -> jdbi.useTransaction(handle -> {
            QuestDao dao = handle.attach(QuestDao.class);
            dao.deleteActive(id, questId);
            dao.deleteProgress(id, questId);
        }));
    }
}
