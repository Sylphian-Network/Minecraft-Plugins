package net.sylphian.minecraft.quests.bridge;

import net.sylphian.minecraft.items.item.ItemRegistry;
import org.bukkit.inventory.ItemStack;

import java.util.Optional;

/**
 * {@link ItemsAccess} backed by Sylphian-Items. Only instantiate behind a runtime
 * presence check for Sylphian-Items.
 */
public final class ItemsBridge implements ItemsAccess {

    @Override
    public Optional<ItemStack> item(String namespacedId) {
        return ItemRegistry.get(namespacedId);
    }

    @Override
    public boolean exists(String namespacedId) {
        return ItemRegistry.exists(namespacedId);
    }
}
