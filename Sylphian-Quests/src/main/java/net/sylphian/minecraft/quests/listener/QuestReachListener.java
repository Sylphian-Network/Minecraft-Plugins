package net.sylphian.minecraft.quests.listener;

import net.sylphian.minecraft.quests.service.QuestService;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;

/** Marks reach objectives when a player enters the target dimension. */
public final class QuestReachListener implements Listener {

    private final QuestService service;

    public QuestReachListener(QuestService service) {
        this.service = service;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        service.onReach(event.getPlayer(), event.getPlayer().getWorld());
    }
}
