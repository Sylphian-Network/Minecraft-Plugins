package net.sylphian.minecraft.npcs.listener;

import net.sylphian.minecraft.npcs.dialogue.DialogueService;
import net.sylphian.minecraft.npcs.render.NpcRenderer;
import net.sylphian.minecraft.npcs.service.NpcService;
import org.bukkit.Location;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jspecify.annotations.Nullable;

/** Drives per-player NPC visibility from join, quit, movement, and world changes. */
public final class NpcViewListener implements Listener {

    private final NpcRenderer renderer;
    private final NpcPacketListener packetListener;
    private final DialogueService dialogueService;
    private final NpcService service;

    public NpcViewListener(NpcRenderer renderer, NpcPacketListener packetListener,
                           DialogueService dialogueService, NpcService service) {
        this.renderer = renderer;
        this.packetListener = packetListener;
        this.dialogueService = dialogueService;
        this.service = service;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        renderer.spawnAllFor(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        renderer.forgetPlayer(event.getPlayer().getUniqueId());
        packetListener.forget(event.getPlayer().getUniqueId());
        dialogueService.forget(event.getPlayer().getUniqueId());
        service.forget(event.getPlayer().getUniqueId());
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!chunkChanged(event.getFrom(), event.getTo())) return;
        renderer.updateFor(event.getPlayer());
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        renderer.forgetPlayer(event.getPlayer().getUniqueId());
        renderer.spawnAllFor(event.getPlayer());
    }

    private static boolean chunkChanged(Location from, @Nullable Location to) {
        if (to == null) return false;
        return from.getBlockX() >> 4 != to.getBlockX() >> 4
                || from.getBlockZ() >> 4 != to.getBlockZ() >> 4;
    }
}
