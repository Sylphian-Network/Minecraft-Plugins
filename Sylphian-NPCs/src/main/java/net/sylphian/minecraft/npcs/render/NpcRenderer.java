package net.sylphian.minecraft.npcs.render;

import com.github.retrooper.packetevents.protocol.entity.type.EntityType;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import io.github.retrooper.packetevents.util.SpigotReflectionUtil;
import net.sylphian.minecraft.npcs.config.NpcConfig;
import net.sylphian.minecraft.npcs.config.NpcDefinition;
import net.sylphian.minecraft.npcs.config.NpcPlacement;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Logger;

/**
 * Owns the live set of {@link NpcEntity} instances built from config and drives
 * per-player visibility. NPCs are shown to a player when they come within range
 * and hidden when they leave. All packet-sending methods must run on the main thread.
 */
public final class NpcRenderer {

    private final SkinService skinService;
    private final Logger logger;
    private final ConcurrentHashMap<Integer, NpcEntity> byEntityId = new ConcurrentHashMap<>();
    private final NpcChunkIndex chunkIndex = new NpcChunkIndex();
    private final NpcViewerIndex viewerIndex = new NpcViewerIndex();

    private volatile NpcConfig config;
    private volatile List<NpcEntity> entities = List.of();
    private volatile List<String> placementDimensions = List.of();

    private final ConcurrentHashMap<UUID, String> worldUidToDimension = new ConcurrentHashMap<>();

    public NpcRenderer(SkinService skinService, NpcConfig config, Logger logger) {
        this.skinService = skinService;
        this.config = config;
        this.logger = logger;
    }

    /** Builds NPC instances from the current config, resolving skins asynchronously. */
    public void build() {
        List<NpcEntity> built = new ArrayList<>();
        byEntityId.clear();
        chunkIndex.clear();
        viewerIndex.clear();
        worldUidToDimension.clear();

        Set<String> dimensions = new LinkedHashSet<>();

        for (NpcPlacement placement : config.placements()) {
            NpcDefinition definition = config.npcs().get(placement.npcId());
            if (definition == null) continue;

            EntityType type = resolveType(definition);
            if (type == null) {
                logger.warning("NPC '" + definition.id() + "' has unknown entity type '"
                        + definition.type() + "'; skipping its placements.");
                continue;
            }

            int entityId = SpigotReflectionUtil.generateEntityId();
            NpcEntity entity = new NpcEntity(definition, type, entityId, UUID.randomUUID(),
                    placement.dimension(), placement.x(), placement.y(), placement.z(),
                    placement.yaw(), placement.pitch(),
                    placement.schedule() != null ? null : placement.movement(),
                    placement.schedule(), config.eyeHeight(), logger);
            entity.setChunkChangeListener(this::onEntityChunkChanged);
            built.add(entity);
            byEntityId.put(entityId, entity);
            chunkIndex.add(entity);
            dimensions.add(placement.dimension());

            if (definition.skin() != null) {
                skinService.resolve(definition.skin(), texture -> {
                    entity.applySkin(texture);
                    reRender(entity);
                });
            }
        }
        entities = List.copyOf(built);
        placementDimensions = List.copyOf(dimensions);
    }

    /** Despawns everything, swaps in a new config, and rebuilds. Callers respawn for online players. */
    public void reload(NpcConfig newConfig) {
        shutdown();
        this.config = newConfig;
        build();
    }

    /** Spawns every in-range NPC the player is not already viewing. */
    public void spawnAllFor(Player player) {
        double rangeSq = rangeSq();
        forEachNearbyNpc(player, entity -> {
            if (!entity.viewers().contains(player.getUniqueId()) && entity.inRangeOf(player, rangeSq)) {
                spawn(entity, player);
            }
        });
    }

    /**
     * Reconciles a player's viewed NPCs after they move: spawn newly in-range, despawn out-of-range.
     * The nearby-chunk pass alone cannot see an NPC the player has jumped away from, so what the
     * player is already viewing is swept separately; a teleport can outrun the chunk radius in one move.
     */
    public void updateFor(Player player) {
        double rangeSq = rangeSq();
        UUID playerId = player.getUniqueId();

        forEachNearbyNpc(player, entity -> {
            if (!entity.viewers().contains(playerId) && entity.inRangeOf(player, rangeSq)) {
                spawn(entity, player);
            }
        });

        for (NpcEntity entity : viewerIndex.viewedBy(playerId)) {
            if (!entity.inRangeOf(player, rangeSq)) {
                despawn(entity, player);
            }
        }
    }

    /**
     * Reconciles which players view a single NPC after it has moved: spawn for nearby players
     * not yet viewing it, despawn for viewers now out of range. Called from the movement tick
     * when a moving NPC crosses a chunk boundary, since no player-move event fires then.
     */
    public void reconcileViewersFor(NpcEntity entity) {
        org.bukkit.Location loc = entity.bukkitLocation();
        if (loc == null || loc.getWorld() == null) return;
        double range = config.viewRange();
        double rangeSq = range * range;
        for (Player player : loc.getWorld().getNearbyPlayers(loc, range)) {
            if (!entity.viewers().contains(player.getUniqueId())) {
                spawn(entity, player);
            }
        }
        for (UUID viewerId : Set.copyOf(entity.viewers())) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer == null) {
                forget(entity, viewerId);
            } else if (!entity.inRangeOf(viewer, rangeSq)) {
                despawn(entity, viewer);
            }
        }
    }

    /** @return the live NPC instances, for the movement and schedule controllers to read. */
    public List<NpcEntity> entities() {
        return entities;
    }

    /** @return the NPC instance for a client entity id, if present. Thread-safe. */
    public Optional<NpcEntity> entityAt(int entityId) {
        return Optional.ofNullable(byEntityId.get(entityId));
    }

    private double rangeSq() {
        double range = config.viewRange();
        return range * range;
    }

    /** Drops a disconnected player from every viewer set without sending packets. */
    public void forgetPlayer(UUID playerId) {
        for (NpcEntity entity : viewerIndex.viewedBy(playerId)) {
            entity.forgetViewer(playerId);
        }
        viewerIndex.forget(playerId);
    }

    /** Rotates each look-at NPC toward each of its viewers. Moving NPCs face their travel direction instead. */
    public void tickLook() {
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            for (NpcEntity entity : viewerIndex.viewedBy(viewer.getUniqueId())) {
                if (entity.looksAtPlayers() && !entity.isMoving()) {
                    entity.lookAt(viewer);
                }
            }
        }
    }

    /** @return true if any NPC uses look-at-players, so the look task is worth scheduling */
    public boolean anyLookAtPlayers() {
        return entities.stream().anyMatch(NpcEntity::looksAtPlayers);
    }

    /** Resolves an interacted client entity id to an NPC id. Thread-safe. */
    public Optional<String> npcAt(int entityId) {
        NpcEntity entity = byEntityId.get(entityId);
        return entity == null ? Optional.empty() : Optional.of(entity.npcId());
    }

    /** Swings the arm of the NPC with the given client entity id for its viewers. Main thread. */
    public void swingArm(int entityId) {
        NpcEntity entity = byEntityId.get(entityId);
        if (entity != null) {
            entity.swingArm();
        }
    }

    /** Despawns all NPCs from every online viewer and clears state. */
    public void shutdown() {
        for (NpcEntity entity : entities) {
            for (UUID viewerId : Set.copyOf(entity.viewers())) {
                Player viewer = Bukkit.getPlayer(viewerId);
                if (viewer != null) {
                    entity.despawnFor(viewer);
                } else {
                    entity.forgetViewer(viewerId);
                }
            }
        }
        entities = List.of();
        byEntityId.clear();
        chunkIndex.clear();
        viewerIndex.clear();
        worldUidToDimension.clear();
        placementDimensions = List.of();
    }

    /** Callback invoked by an NPC when it crosses a chunk boundary. */
    void onEntityChunkChanged(NpcEntity entity, NpcChunkKey newChunk) {
        chunkIndex.move(entity, newChunk);
    }

    private void forEachNearbyNpc(Player player, Consumer<NpcEntity> action) {
        String dimension = dimensionOf(player.getWorld());
        if (dimension == null) return;

        org.bukkit.Location loc = player.getLocation();
        int centerChunkX = loc.getBlockX() >> 4;
        int centerChunkZ = loc.getBlockZ() >> 4;
        int chunkRadius = (int) Math.ceil(config.viewRange() / 16.0);

        chunkIndex.forEachInRange(dimension, centerChunkX, centerChunkZ, chunkRadius, action);
    }

    /** @return the placement dimension the world hosts, or null if no placement targets it */
    private @Nullable String dimensionOf(World world) {
        String cached = worldUidToDimension.get(world.getUID());
        if (cached != null) return cached;

        for (String dimension : placementDimensions) {
            World resolved = NpcEntity.resolveWorld(dimension);
            if (resolved != null && resolved.getUID().equals(world.getUID())) {
                worldUidToDimension.put(world.getUID(), dimension);
                return dimension;
            }
        }
        return null;
    }

    private static @Nullable EntityType resolveType(NpcDefinition definition) {
        if (definition.isPlayer()) return EntityTypes.PLAYER;
        String name = definition.type().toLowerCase(Locale.ROOT);
        EntityType type = EntityTypes.getByName(name);
        return type != null ? type : EntityTypes.getByName("minecraft:" + name);
    }

    private void reRender(NpcEntity entity) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (entity.viewers().contains(player.getUniqueId())) {
                despawn(entity, player);
                spawn(entity, player);
            }
        }
    }

    private void spawn(NpcEntity entity, Player player) {
        entity.spawnFor(player);
        viewerIndex.spawned(player.getUniqueId(), entity);
    }

    private void despawn(NpcEntity entity, Player player) {
        entity.despawnFor(player);
        viewerIndex.despawned(player.getUniqueId(), entity);
    }

    private void forget(NpcEntity entity, UUID playerId) {
        entity.forgetViewer(playerId);
        viewerIndex.despawned(playerId, entity);
    }
}
