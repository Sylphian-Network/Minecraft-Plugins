package net.sylphian.minecraft.gathering.bridge;

import net.sylphian.minecraft.gathering.event.NodeHarvestedEvent;
import net.sylphian.minecraft.gathering.objective.GatherObjectiveType;
import net.sylphian.minecraft.quests.api.QuestObjectiveRegistry;
import net.sylphian.minecraft.quests.api.QuestProvider;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.util.Map;

/**
 * Isolates every reference to Sylphian-Quests, an optional dependency. Registers the
 * {@code gather} objective kind and reports harvested items so gather objectives advance.
 * Only instantiated and registered behind a runtime presence check, so its Quests classes
 * are never linked when that plugin is absent.
 */
public final class QuestsBridge implements Listener {

    /** Registers the gather objective kind into the Quests registry. */
    public void registerObjectiveTypes() {
        QuestObjectiveRegistry.register(new GatherObjectiveType());
    }

    /** Removes Sylphian-Gathering's objective kinds from the Quests registry. */
    public void unregisterObjectiveTypes() {
        QuestObjectiveRegistry.unregister("sylphian-gathering");
    }

    /** Reports each harvested item as gather progress. Fired on the main thread. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onHarvested(NodeHarvestedEvent event) {
        if (!QuestProvider.isAvailable()) return;
        Player player = event.player();
        for (Map.Entry<String, Integer> given : event.itemsGiven().entrySet()) {
            QuestProvider.get().reportProgress(player, "gather", given.getKey(), given.getValue());
        }
    }
}
