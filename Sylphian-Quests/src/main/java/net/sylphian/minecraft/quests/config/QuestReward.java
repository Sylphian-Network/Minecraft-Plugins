package net.sylphian.minecraft.quests.config;

import java.math.BigDecimal;

/** A single reward granted when a quest is completed. */
public sealed interface QuestReward
        permits QuestReward.ItemReward, QuestReward.CurrencyReward, QuestReward.SkillXpReward {

    /** Give {@code amount} of a namespaced Sylphian item. Ignored if Sylphian-Items is not installed. */
    record ItemReward(String itemId, int amount) implements QuestReward {}

    /** Deposit currency. Ignored if Sylphian-Economy is not installed. */
    record CurrencyReward(BigDecimal amount) implements QuestReward {}

    /** Award skill XP. Ignored if Sylphian-Skills is not installed. */
    record SkillXpReward(String skillId, long amount) implements QuestReward {}
}
