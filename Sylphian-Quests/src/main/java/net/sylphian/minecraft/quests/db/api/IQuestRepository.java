package net.sylphian.minecraft.quests.db.api;

import net.sylphian.minecraft.quests.config.FlagEffects;
import net.sylphian.minecraft.quests.db.models.PendingReward;
import net.sylphian.minecraft.quests.db.models.PlayerQuestSnapshot;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Contract for quest persistence. All methods return CompletableFuture so database
 * access never blocks the main server thread.
 */
public interface IQuestRepository {

    /**
     * Loads a player's full quest state in one batch.
     *
     * @param uuid the player's UUID
     * @return a future of the player's snapshot
     */
    CompletableFuture<PlayerQuestSnapshot> load(UUID uuid);

    /**
     * Marks a quest accepted and seeds its objective progress rows.
     *
     * @param uuid            the player's UUID
     * @param questId         the quest id
     * @param initialProgress objective id to starting progress for event-tracked objectives
     * @param flags           flag changes to apply in the same transaction, all-or-nothing
     * @return a future that completes when saved
     */
    CompletableFuture<Void> accept(UUID uuid, String questId,
                                   Map<String, Integer> initialProgress, FlagEffects flags);

    /**
     * Adds {@code delta} to an event-tracked objective's progress.
     *
     * @param uuid        the player's UUID
     * @param questId     the quest id
     * @param objectiveId the objective's stable id
     * @param delta       the amount to add
     * @return a future that completes when saved
     */
    CompletableFuture<Void> incrementProgress(UUID uuid, String questId, String objectiveId, int delta);

    /**
     * Sets an event-tracked objective's progress to an absolute value.
     *
     * @param uuid        the player's UUID
     * @param questId     the quest id
     * @param objectiveId the objective's stable id
     * @param value       the new value
     * @return a future that completes when saved
     */
    CompletableFuture<Void> setProgress(UUID uuid, String questId, String objectiveId, int value);

    /**
     * Records a completion, clears the active + progress rows, and queues the quest's
     * rewards for delivery, all in one transaction.
     *
     * @param uuid         the player's UUID
     * @param questId      the quest id
     * @param queueRewards whether to queue a delivery; pass false when the quest has no rewards
     * @param flags        flag changes to apply in the same transaction, written before the
     *                     delivery is queued so a reward gated on one of them sees it
     * @return a future of every delivery the player is owed, including the one just queued
     */
    CompletableFuture<List<PendingReward>> complete(UUID uuid, String questId,
                                                    boolean queueRewards, FlagEffects flags);

    /**
     * Reads the reward deliveries a player is still owed, oldest first.
     *
     * @param uuid the player's UUID
     * @return a future of the queued deliveries, empty when none are outstanding
     */
    CompletableFuture<List<PendingReward>> pendingRewards(UUID uuid);

    /**
     * Clears one queued reward delivery, once its rewards are in the player's hands.
     *
     * @param uuid       the player's UUID
     * @param deliveryId the delivery's id
     * @return a future that completes when cleared
     */
    CompletableFuture<Void> clearPendingReward(UUID uuid, String deliveryId);

    /**
     * Clears all active, progress, completion, and queued reward rows for a quest (admin reset),
     * plus the flags the quest itself writes, so the choice it recorded can be made again.
     *
     * @param uuid     the player's UUID
     * @param questId  the quest id
     * @param flagKeys the flag keys to clear alongside it; empty to leave every flag alone
     * @return a future that completes when cleared
     */
    CompletableFuture<Void> reset(UUID uuid, String questId, Collection<String> flagKeys);

    /**
     * Clears the active and progress rows for a quest (voluntary player abandon), leaving
     * completion history and every flag untouched, so a player cannot re-roll a locked-in
     * story choice for free by abandoning and re-accepting.
     *
     * @param uuid    the player's UUID
     * @param questId the quest id
     * @return a future that completes when cleared
     */
    CompletableFuture<Void> abandon(UUID uuid, String questId);

    /**
     * Sets a player's story flag to a value, inserting or updating.
     *
     * @param uuid  the player's UUID
     * @param key   the flag key
     * @param value the flag value
     * @return a future that completes when saved
     */
    CompletableFuture<Void> setFlag(UUID uuid, String key, String value);

    /**
     * Removes a player's story flag. Clearing differs from setting {@code "false"}: a cleared flag
     * satisfies no comparison at all, while {@code "false"} still matches {@code flag:key=false}.
     *
     * @param uuid the player's UUID
     * @param key  the flag key
     * @return a future that completes when cleared
     */
    CompletableFuture<Void> clearFlag(UUID uuid, String key);

    /**
     * Applies a batch of flag changes in one transaction, outside any quest lifecycle point.
     *
     * @param uuid  the player's UUID
     * @param flags the changes to apply
     * @return a future that completes when saved
     */
    CompletableFuture<Void> applyFlags(UUID uuid, FlagEffects flags);
}
