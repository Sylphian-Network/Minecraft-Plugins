package net.sylphian.minecraft.cooking.bridge;

import net.sylphian.minecraft.cooking.event.CookingCompleteEvent;
import net.sylphian.minecraft.cooking.objective.CookObjectiveType;
import net.sylphian.minecraft.quests.api.QuestObjectiveRegistry;
import net.sylphian.minecraft.quests.api.QuestProvider;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/**
 * Isolates every reference to Sylphian-Quests, an optional dependency. Registers the
 * {@code cook} objective kind and reports completed cooks so cook objectives advance.
 * Only instantiated and registered behind a runtime presence check, so its Quests classes
 * are never linked when that plugin is absent.
 */
public final class QuestsBridge implements Listener {

    /** Registers the cook objective kind into the Quests registry. */
    public void registerObjectiveTypes() {
        QuestObjectiveRegistry.register(new CookObjectiveType());
    }

    /** Removes Sylphian-Cooking's objective kinds from the Quests registry. */
    public void unregisterObjectiveTypes() {
        QuestObjectiveRegistry.unregister("sylphian-cooking");
    }

    /** Reports each completed cook as cook progress. Fired on the main thread. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onCooked(CookingCompleteEvent event) {
        if (!QuestProvider.isAvailable()) return;
        Player player = Bukkit.getPlayer(event.getLastInteractor());
        if (player == null) return;
        QuestProvider.get().reportProgress(player, "cook", event.getRecipe().id(), 1);
    }
}
