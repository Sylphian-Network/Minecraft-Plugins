package net.sylphian.minecraft.quests.service;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.sylphian.minecraft.quests.bridge.EconomyAccess;
import net.sylphian.minecraft.quests.bridge.ItemsAccess;
import net.sylphian.minecraft.quests.bridge.SkillsAccess;
import net.sylphian.minecraft.quests.config.QuestDefinition;
import net.sylphian.minecraft.quests.config.QuestReward;
import net.sylphian.minecraft.quests.config.QuestRewardEntry;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

/**
 * Grants quest rewards, each guarded by whether its backing plugin is installed.
 * A reward whose plugin is absent is skipped and logged rather than failing the turn-in.
 */
public final class RewardService {

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private final Logger logger;
    private final @Nullable ItemsAccess items;
    private final @Nullable EconomyAccess economy;
    private final @Nullable SkillsAccess skills;

    public RewardService(Logger logger, @Nullable ItemsAccess items,
                         @Nullable EconomyAccess economy, @Nullable SkillsAccess skills) {
        this.logger = logger;
        this.items = items;
        this.economy = economy;
        this.skills = skills;
    }

    /**
     * What a call to {@link #grant} handed over.
     *
     * @param summary a line per granted reward, for display
     * @param settled completes once every reward has actually landed, exceptionally if one
     *                did not; inventory and XP rewards land immediately, currency does not
     */
    public record Granted(List<Component> summary, CompletableFuture<Void> settled) {}

    /**
     * Grants the given rewards to the player on the main thread.
     *
     * @param player  the player
     * @param quest   the completed quest, for logging
     * @param entries the rewards to grant, already filtered by their conditions
     * @return the display summary, and a future for when the grants have all landed
     */
    public Granted grant(Player player, QuestDefinition quest, List<QuestRewardEntry> entries) {
        List<Component> summary = new ArrayList<>();
        List<CompletableFuture<Void>> pending = new ArrayList<>();
        for (QuestRewardEntry entry : entries) {
            switch (entry.reward()) {
                case QuestReward.ItemReward item -> {
                    if (items == null) {
                        skip(quest, "item", "Sylphian-Items");
                        continue;
                    }
                    items.item(item.itemId()).ifPresentOrElse(stack -> {
                        stack.setAmount(item.amount());
                        give(player, stack);
                        summary.add(MINI.deserialize("<white>+ " + item.amount() + "x " + MINI.escapeTags(item.itemId())));
                    }, () -> logger.warning("Quest '" + quest.id() + "' item reward '" + item.itemId() + "' is unknown."));
                }
                case QuestReward.CurrencyReward currency -> {
                    if (economy == null) {
                        skip(quest, "currency", "Sylphian-Economy");
                        continue;
                    }
                    pending.add(economy.deposit(player.getUniqueId(), currency.amount()));
                    summary.add(MINI.deserialize("<white>+ " + currency.amount().toPlainString() + " coins"));
                }
                case QuestReward.SkillXpReward xp -> {
                    if (skills == null) {
                        skip(quest, "skill-xp", "Sylphian-Skills");
                        continue;
                    }
                    skills.awardXp(player, xp.skillId(), xp.amount());
                    summary.add(MINI.deserialize("<white>+ " + xp.amount() + " " + MINI.escapeTags(xp.skillId()) + " XP"));
                }
            }
        }
        return new Granted(summary, CompletableFuture.allOf(pending.toArray(CompletableFuture[]::new)));
    }

    private void give(Player player, ItemStack stack) {
        Map<Integer, ItemStack> leftover = player.getInventory().addItem(stack);
        for (ItemStack rem : leftover.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), rem);
        }
    }

    private void skip(QuestDefinition quest, String type, String plugin) {
        logger.warning("Quest '" + quest.id() + "' has a " + type + " reward but " + plugin + " is not installed; skipping it.");
    }
}
