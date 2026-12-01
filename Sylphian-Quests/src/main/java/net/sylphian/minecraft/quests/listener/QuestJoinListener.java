package net.sylphian.minecraft.quests.listener;

import net.sylphian.minecraft.quests.service.QuestService;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Seeds a player's quest state on join and drops it on quit. */
public final class QuestJoinListener implements Listener {

    private final QuestService service;

    public QuestJoinListener(QuestService service) {
        this.service = service;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        service.seed(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        service.forget(event.getPlayer().getUniqueId());
    }
}
