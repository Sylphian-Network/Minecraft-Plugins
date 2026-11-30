package net.sylphian.minecraft.fishing.bridge;

import net.sylphian.minecraft.fishing.event.FishCaughtEvent;
import net.sylphian.minecraft.fishing.objective.FishObjectiveType;
import net.sylphian.minecraft.quests.api.QuestObjectiveRegistry;
import net.sylphian.minecraft.quests.api.QuestProvider;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/**
 * Isolates every reference to Sylphian-Quests, an optional dependency. Registers the
 * {@code fish} objective kind and reports catches so fish objectives advance. Only
 * instantiated and registered behind a runtime presence check, so its Quests classes
 * are never linked when that plugin is absent.
 */
public final class QuestsBridge implements Listener {

    /** Registers the fish objective kind into the Quests registry. */
    public void registerObjectiveTypes() {
        QuestObjectiveRegistry.register(new FishObjectiveType());
    }

    /** Removes Sylphian-Fishing's objective kinds from the Quests registry. */
    public void unregisterObjectiveTypes() {
        QuestObjectiveRegistry.unregister("sylphian-fishing");
    }

    /** Reports each catch as fish progress. Fired on the main thread. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onCaught(FishCaughtEvent event) {
        if (!QuestProvider.isAvailable()) return;
        QuestProvider.get().reportProgress(event.player(), "fish", event.fishId(), 1);
    }
}
