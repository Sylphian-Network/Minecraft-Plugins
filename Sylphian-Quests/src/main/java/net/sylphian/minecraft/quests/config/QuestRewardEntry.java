package net.sylphian.minecraft.quests.config;

import org.jspecify.annotations.Nullable;

/**
 * A reward and the condition gating it.
 *
 * <p>{@code label} is author-written prose shown beside the reward on the offer screen in
 * place of the raw condition. It is required whenever {@code condition} is present.</p>
 *
 * @param reward    the reward itself
 * @param condition the condition that must hold at turn-in, or null to always grant
 * @param label     the player-facing note describing when this is granted, or null when unconditional
 */
public record QuestRewardEntry(
        QuestReward reward,
        @Nullable String condition,
        @Nullable String label) {

    /**
     * @param reward the reward to grant unconditionally
     * @return an entry with no condition
     */
    public static QuestRewardEntry always(QuestReward reward) {
        return new QuestRewardEntry(reward, null, null);
    }

    public boolean isConditional() {
        return condition != null;
    }
}
