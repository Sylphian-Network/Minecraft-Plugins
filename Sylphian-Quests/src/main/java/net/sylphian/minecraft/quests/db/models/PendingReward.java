package net.sylphian.minecraft.quests.db.models;

/**
 * A recorded completion whose rewards have not reached the player yet.
 *
 * <p>The row is written in the same transaction as the completion and cleared once the
 * rewards are granted; a shutdown in between leaves the delivery owed. The rewards
 * themselves are read from the quest definition at delivery time.</p>
 *
 * @param deliveryId the row's id, used to clear it once delivered
 * @param questId    the completed quest
 * @param queuedAt   epoch seconds the completion was recorded
 */
public record PendingReward(String deliveryId, String questId, long queuedAt) {}
