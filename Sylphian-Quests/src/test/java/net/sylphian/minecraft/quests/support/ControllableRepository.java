package net.sylphian.minecraft.quests.support;

import net.sylphian.minecraft.quests.config.FlagEffects;
import net.sylphian.minecraft.quests.db.api.IQuestRepository;
import net.sylphian.minecraft.quests.db.models.PendingReward;
import net.sylphian.minecraft.quests.db.models.PlayerQuestSnapshot;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Wraps a real repository so a test can make one operation fail, and counts the calls
 * that reached the delegate.
 */
public final class ControllableRepository implements IQuestRepository {

    private final IQuestRepository delegate;
    private final AtomicInteger completeCalls = new AtomicInteger();
    private final AtomicInteger incrementCalls = new AtomicInteger();
    private final AtomicInteger setProgressCalls = new AtomicInteger();
    private final AtomicInteger clearPendingCalls = new AtomicInteger();

    private volatile @Nullable String failing;

    public ControllableRepository(IQuestRepository delegate) {
        this.delegate = delegate;
    }

    /**
     * Makes one operation fail on every subsequent call.
     *
     * @param operation the method name, e.g. {@code "complete"}, or null to stop failing
     */
    public void failOn(@Nullable String operation) {
        this.failing = operation;
    }

    public int completeCalls() {
        return completeCalls.get();
    }

    public int incrementCalls() {
        return incrementCalls.get();
    }

    public int setProgressCalls() {
        return setProgressCalls.get();
    }

    public int clearPendingCalls() {
        return clearPendingCalls.get();
    }

    private <T> @Nullable CompletableFuture<T> failureFor(String operation) {
        if (!operation.equals(failing)) return null;
        return CompletableFuture.failedFuture(new IllegalStateException("injected " + operation + " failure"));
    }

    @Override
    public CompletableFuture<PlayerQuestSnapshot> load(UUID uuid) {
        CompletableFuture<PlayerQuestSnapshot> failure = failureFor("load");
        return failure != null ? failure : delegate.load(uuid);
    }

    @Override
    public CompletableFuture<Void> accept(UUID uuid, String questId,
                                          Map<String, Integer> initialProgress, FlagEffects flags) {
        CompletableFuture<Void> failure = failureFor("accept");
        return failure != null ? failure : delegate.accept(uuid, questId, initialProgress, flags);
    }

    @Override
    public CompletableFuture<Void> incrementProgress(UUID uuid, String questId, String objectiveId, int delta) {
        incrementCalls.incrementAndGet();
        CompletableFuture<Void> failure = failureFor("incrementProgress");
        return failure != null ? failure : delegate.incrementProgress(uuid, questId, objectiveId, delta);
    }

    @Override
    public CompletableFuture<Void> setProgress(UUID uuid, String questId, String objectiveId, int value) {
        setProgressCalls.incrementAndGet();
        CompletableFuture<Void> failure = failureFor("setProgress");
        return failure != null ? failure : delegate.setProgress(uuid, questId, objectiveId, value);
    }

    @Override
    public CompletableFuture<List<PendingReward>> complete(UUID uuid, String questId,
                                                           boolean queueRewards, FlagEffects flags) {
        completeCalls.incrementAndGet();
        CompletableFuture<List<PendingReward>> failure = failureFor("complete");
        return failure != null ? failure : delegate.complete(uuid, questId, queueRewards, flags);
    }

    @Override
    public CompletableFuture<List<PendingReward>> pendingRewards(UUID uuid) {
        CompletableFuture<List<PendingReward>> failure = failureFor("pendingRewards");
        return failure != null ? failure : delegate.pendingRewards(uuid);
    }

    @Override
    public CompletableFuture<Void> clearPendingReward(UUID uuid, String deliveryId) {
        clearPendingCalls.incrementAndGet();
        CompletableFuture<Void> failure = failureFor("clearPendingReward");
        return failure != null ? failure : delegate.clearPendingReward(uuid, deliveryId);
    }

    @Override
    public CompletableFuture<Void> reset(UUID uuid, String questId, Collection<String> flagKeys) {
        CompletableFuture<Void> failure = failureFor("reset");
        return failure != null ? failure : delegate.reset(uuid, questId, flagKeys);
    }

    @Override
    public CompletableFuture<Void> abandon(UUID uuid, String questId) {
        CompletableFuture<Void> failure = failureFor("abandon");
        return failure != null ? failure : delegate.abandon(uuid, questId);
    }

    @Override
    public CompletableFuture<Void> setFlag(UUID uuid, String key, String value) {
        CompletableFuture<Void> failure = failureFor("setFlag");
        return failure != null ? failure : delegate.setFlag(uuid, key, value);
    }

    @Override
    public CompletableFuture<Void> clearFlag(UUID uuid, String key) {
        CompletableFuture<Void> failure = failureFor("clearFlag");
        return failure != null ? failure : delegate.clearFlag(uuid, key);
    }

    @Override
    public CompletableFuture<Void> applyFlags(UUID uuid, FlagEffects flags) {
        CompletableFuture<Void> failure = failureFor("applyFlags");
        return failure != null ? failure : delegate.applyFlags(uuid, flags);
    }
}
