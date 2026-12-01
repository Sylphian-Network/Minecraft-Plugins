package net.sylphian.minecraft.quests.item;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Counts and removes custom Sylphian-Items by their PDC key {@code <namespace>:item_id}.
 * Works whether or not Sylphian-Items is installed.
 */
public final class QuestItemMatcher {

    private QuestItemMatcher() {}

    /**
     * Checks whether a reference is a usable {@code <namespace>:<item-id>} pair, i.e. both
     * halves are present and the namespace is a legal {@link NamespacedKey} namespace.
     *
     * @param namespacedId the item reference to check
     * @return true if {@link #count} and {@link #take} can act on it
     */
    public static boolean isValidReference(String namespacedId) {
        return pdcKey(namespacedId) != null;
    }

    /**
     * Counts how many of a namespaced item a player holds in storage.
     *
     * @param player       the player
     * @param namespacedId the item reference, e.g. {@code "sylphian-mining:iron_ore_chunk"}
     * @return the total amount held, or zero if the reference is unusable
     */
    public static int count(Player player, String namespacedId) {
        NamespacedKey key = pdcKey(namespacedId);
        if (key == null) return 0;
        String itemId = namespacedId.substring(namespacedId.indexOf(':') + 1);

        int total = 0;
        for (ItemStack stack : player.getInventory().getStorageContents()) {
            if (matches(stack, key, itemId)) total += stack.getAmount();
        }
        return total;
    }

    /**
     * Removes up to {@code amount} of a namespaced item from a player's storage.
     *
     * @param player       the player
     * @param namespacedId the item reference
     * @param amount       the amount to remove
     * @return the stacks actually taken, which total less than {@code amount} if the
     *         player did not hold enough or the reference is unusable; pass them to
     *         {@link #restore} to undo
     */
    public static List<ItemStack> take(Player player, String namespacedId, int amount) {
        NamespacedKey key = pdcKey(namespacedId);
        if (key == null) return List.of();
        String itemId = namespacedId.substring(namespacedId.indexOf(':') + 1);

        List<ItemStack> taken = new ArrayList<>();
        int remaining = amount;
        ItemStack[] storage = player.getInventory().getStorageContents();
        for (int i = 0; i < storage.length && remaining > 0; i++) {
            ItemStack stack = storage[i];
            if (!matches(stack, key, itemId)) continue;
            int take = Math.min(remaining, stack.getAmount());
            ItemStack removed = stack.clone();
            removed.setAmount(take);
            taken.add(removed);
            int left = stack.getAmount() - take;
            if (left <= 0) {
                storage[i] = null;
            } else {
                stack.setAmount(left);
            }
            remaining -= take;
        }
        player.getInventory().setStorageContents(storage);
        return taken;
    }

    /**
     * Gives stacks back to a player, dropping at their feet whatever does not fit.
     *
     * @param player the player
     * @param stacks the stacks to return, as handed back by {@link #take}
     */
    public static void restore(Player player, List<ItemStack> stacks) {
        if (stacks.isEmpty()) return;
        Map<Integer, ItemStack> leftover = player.getInventory().addItem(stacks.toArray(ItemStack[]::new));
        for (ItemStack rem : leftover.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), rem);
        }
    }

    /**
     * Builds the PDC key an item reference is stored under. Never throws on a malformed
     * reference: these arrive straight from quest config and are read while rendering a dialog.
     *
     * @param namespacedId the item reference
     * @return the key, or null if either half is missing or the namespace is illegal
     */
    private static @Nullable NamespacedKey pdcKey(String namespacedId) {
        int colon = namespacedId.indexOf(':');
        if (colon <= 0 || colon == namespacedId.length() - 1) return null;
        try {
            return new NamespacedKey(namespacedId.substring(0, colon), "item_id");
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static boolean matches(ItemStack stack, NamespacedKey key, String itemId) {
        if (stack == null || stack.getType().isAir()) return false;
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return false;
        return itemId.equals(meta.getPersistentDataContainer().get(key, PersistentDataType.STRING));
    }
}
