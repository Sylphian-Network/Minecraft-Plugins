package net.sylphian.minecraft.quests.bridge;

import org.bukkit.inventory.ItemStack;

import java.util.Optional;

/** Reads custom items from Sylphian-Items. Absent when that plugin is not installed. */
public interface ItemsAccess {

    /**
     * Builds a custom item by its namespaced id.
     *
     * @param namespacedId the item reference, e.g. {@code "sylphian-mining:iron_ore_chunk"}
     * @return the built item, or empty if unknown
     */
    Optional<ItemStack> item(String namespacedId);

    /**
     * Checks whether an item id resolves, without building it or logging a warning
     * when it does not. Use this for validation rather than {@link #item(String)}.
     *
     * @param namespacedId the item reference to check
     * @return true if a registered provider recognises the id
     */
    boolean exists(String namespacedId);
}
