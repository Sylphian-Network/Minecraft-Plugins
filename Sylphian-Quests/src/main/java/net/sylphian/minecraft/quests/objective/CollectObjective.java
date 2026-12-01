package net.sylphian.minecraft.quests.objective;

import net.sylphian.minecraft.quests.api.ObjectiveLabels;
import net.sylphian.minecraft.quests.api.ObjectiveServices;
import net.sylphian.minecraft.quests.api.QuestObjective;
import net.sylphian.minecraft.quests.api.TurnInResult;
import net.sylphian.minecraft.quests.item.QuestItemMatcher;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.List;

/** Collect and hand in {@code amount} of a namespaced Sylphian item; consumed on turn-in. */
public record CollectObjective(String id, String itemId, int amount) implements QuestObjective {

    @Override public String typeId() { return "collect"; }
    @Override public boolean eventTracked() { return false; }
    @Override public int requiredCount() { return amount; }

    @Override
    public int current(Player player, int stored, ObjectiveServices services) {
        return QuestItemMatcher.count(player, itemId);
    }

    @Override
    public String label(Player player) {
        return "Collect " + ObjectiveLabels.shortItemName(itemId);
    }

    @Override
    public TurnInResult onTurnIn(Player player, ObjectiveServices services) {
        List<ItemStack> taken = QuestItemMatcher.take(player, itemId, amount);
        int total = taken.stream().mapToInt(ItemStack::getAmount).sum();
        if (total < amount) {
            QuestItemMatcher.restore(player, taken);
            return TurnInResult.refused("You no longer have "
                    + amount + "x " + ObjectiveLabels.shortItemName(itemId) + " to hand in.");
        }
        return TurnInResult.consumed(p -> QuestItemMatcher.restore(p, taken));
    }
}
