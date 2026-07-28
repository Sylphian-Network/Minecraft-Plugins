package net.sylphian.minecraft.npcs.listener;

import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity.InteractAction;
import net.sylphian.minecraft.npcs.service.NpcService;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Listens for the client interact-entity packet and dispatches right-clicks on our NPCs.
 * Runs on a Netty thread, so all Bukkit work is hopped to the main thread.
 *
 * <p>A right-click delivers both an {@code INTERACT_AT} and an {@code INTERACT}
 * packet (and an off-hand copy), so a short per-player window collapses them into
 * a single dispatch. Left-click (attack) packets are not delivered for packet-based
 * fake entities, so they are ignored.</p>
 */
public final class NpcPacketListener extends PacketListenerAbstract {

    private static final long DEDUPE_MILLIS = 200L;

    private record InteractKey(UUID playerId, int entityId) {}

    private final Plugin plugin;
    private final NpcService service;
    private final Map<InteractKey, Long> lastInteract = new ConcurrentHashMap<>();

    private volatile boolean debug;

    public NpcPacketListener(Plugin plugin, NpcService service) {
        super(PacketListenerPriority.NORMAL);
        this.plugin = plugin;
        this.service = service;
    }

    public void setDebug(boolean debug) {
        this.debug = debug;
    }

    /** Drops a disconnected player's dedupe state. */
    public void forget(UUID playerId) {
        lastInteract.keySet().removeIf(key -> key.playerId().equals(playerId));
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.INTERACT_ENTITY) return;

        WrapperPlayClientInteractEntity wrapper = new WrapperPlayClientInteractEntity(event);
        InteractAction action = wrapper.getAction();
        if (action == InteractAction.ATTACK) return;

        int entityId = wrapper.getEntityId();
        if (service.npcAt(entityId).isEmpty()) return;

        Player player = event.getPlayer();
        if (player == null) return;

        InteractKey key = new InteractKey(player.getUniqueId(), entityId);
        long now = System.currentTimeMillis();
        Long previous = lastInteract.get(key);
        if (previous != null && now - previous < DEDUPE_MILLIS) return;
        lastInteract.put(key, now);

        if (debug) {
            plugin.getLogger().info("[debug] NPC interact: entityId=" + entityId + " action=" + action
                    + " hand=" + wrapper.getHand() + " player=" + player.getName());
        }

        Bukkit.getScheduler().runTask(plugin, () -> service.dispatch(player, entityId));
    }
}
