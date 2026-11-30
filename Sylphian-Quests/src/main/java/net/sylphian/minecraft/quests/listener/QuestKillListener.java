package net.sylphian.minecraft.quests.listener;

import net.sylphian.minecraft.quests.service.QuestService;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;

/** Advances kill objectives when a player kills a tracked entity type. */
public final class QuestKillListener implements Listener {

    private final QuestService service;

    public QuestKillListener(QuestService service) {
        this.service = service;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null) return;
        service.reportProgress(killer, "kill", event.getEntity().getType().getKey().toString(), 1);
    }
}
