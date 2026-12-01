package net.sylphian.minecraft.npcs.listener;

import net.sylphian.minecraft.npcs.dialogue.DialogueService;
import net.sylphian.minecraft.npcs.render.NpcRenderer;
import net.sylphian.minecraft.npcs.service.NpcService;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/** Drives per-player NPC visibility from join, quit, movement, teleports, respawns, and world changes. */
public final class NpcViewListener implements Listener {

    private final Plugin plugin;
    private final NpcRenderer renderer;
    private final NpcPacketListener packetListener;
    private final DialogueService dialogueService;
    private final NpcService service;

    public NpcViewListener(Plugin plugin, NpcRenderer renderer, NpcPacketListener packetListener,
                           DialogueService dialogueService, NpcService service) {
        this.plugin = plugin;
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

    /**
     * Reconciles after a same-world teleport. {@link PlayerTeleportEvent} has its own handler list,
     * so {@link #onMove} never sees it; a cross-world teleport is left to {@link #onWorldChange}.
     */
    @EventHandler(ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (!Objects.equals(event.getFrom().getWorld(), event.getTo().getWorld())) return;
        updateNextTick(event.getPlayer());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        updateNextTick(event.getPlayer());
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        renderer.forgetPlayer(event.getPlayer().getUniqueId());
        renderer.spawnAllFor(event.getPlayer());
    }

    /** Reconciles on the next tick, once the destination has actually been applied to the player. */
    private void updateNextTick(Player player) {
        if (!plugin.isEnabled()) return;
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                renderer.updateFor(player);
            }
        });
    }

    private static boolean chunkChanged(Location from, @Nullable Location to) {
        if (to == null) return false;
        return from.getBlockX() >> 4 != to.getBlockX() >> 4
                || from.getBlockZ() >> 4 != to.getBlockZ() >> 4;
    }
}
