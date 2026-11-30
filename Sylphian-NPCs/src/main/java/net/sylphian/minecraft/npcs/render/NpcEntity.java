package net.sylphian.minecraft.npcs.render;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.entity.pose.EntityPose;
import com.github.retrooper.packetevents.protocol.entity.type.EntityType;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.player.Equipment;
import com.github.retrooper.packetevents.protocol.player.EquipmentSlot;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.player.TextureProperty;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.protocol.world.Location;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.util.Vector3f;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityAnimation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityAnimation.EntityAnimationType;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEquipment;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityHeadLook;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityRelativeMoveAndRotation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityRotation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityTeleport;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoRemove;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetPassengers;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams;
import io.github.retrooper.packetevents.util.SpigotConversionUtil;
import io.github.retrooper.packetevents.util.SpigotReflectionUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.sylphian.minecraft.npcs.config.MovementSpec;
import net.sylphian.minecraft.npcs.config.NpcDefinition;
import net.sylphian.minecraft.npcs.config.Schedule;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.logging.Logger;

/**
 * One placed NPC's packet-level state. Renders per player via packets; the set
 * of players currently shown the NPC is tracked in {@link #viewers}. No
 * server-side entity exists.
 */
public final class NpcEntity {

    // The name hologram rides the NPC as a passenger, so the client keeps it locked to the body's
    // own interpolated position instead of us re-sending its position every movement tick. A
    // passenger sits at the vehicle's attachment point, so the height above the head comes from the
    // display's translation; that translation is applied inside the billboard rotation, so the
    // billboard is yaw-only (VERTICAL) to stop the offset orbiting when viewed from a steep angle.
    private static final float NAME_TRANSLATION_Y = 0.7f;
    private static final byte BILLBOARD_VERTICAL = 1;
    private static final int DISPLAY_TELEPORT_DURATION_INDEX = 10;
    private static final int DISPLAY_TRANSLATION_INDEX = 11;
    private static final int DISPLAY_BILLBOARD_INDEX = 15;
    private static final int TEXT_DISPLAY_TEXT_INDEX = 23;
    private static final int TELEPORT_DURATION_TICKS = 1;
    private static final int SKIN_PARTS_INDEX = 16;
    private static final byte ALL_SKIN_PARTS = 0x7F;
    private static final int ENTITY_FLAGS_INDEX = 0;
    private static final int POSE_INDEX = 6;
    private static final byte SNEAKING_FLAG = 0x02;
    private static final byte INVISIBLE_FLAG = 0x20;
    private static final double MAX_RELATIVE_MOVE = 7.99;

    // A relative-move delta is quantised to 1/4096 of a block, so a client walking a long route
    // drifts from the authoritative position. Every this many hops the move goes out as an
    // absolute teleport instead, capping the drift a walk can accumulate.
    private static final int MOVES_PER_RESYNC = 100;

    // Seat-mount constants for sitting NPCs. The marker index and Y offset are protocol/visual
    // details verified on a live client; a marker armor stand has a zero hitbox, so clicks pass
    // through to the seated NPC and the passenger sits at the seat position.
    private static final int ARMORSTAND_FLAGS_INDEX = 15;
    private static final byte ARMORSTAND_MARKER = 0x10;
    private static final double SEAT_Y_OFFSET = 0.0;

    private final NpcDefinition definition;
    private final int entityId;
    private final int nameEntityId;
    private final boolean hologramName;
    private final String teamName;
    private final UUID uuid;
    private final String dimension;

    // Live pose, confined to the main thread (the movement tick and all view events run there).
    private double x;
    private double y;
    private double z;
    private float yaw;
    private final float pitch;
    private final @Nullable MovementSpec movement;
    private final @Nullable Schedule schedule;
    private final int seatEntityId;
    private final EntityType entityType;
    private final String profileName;
    private final double eyeHeight;
    private final List<Equipment> equipment;
    private final boolean swingOnInteract;
    private final Logger logger;
    private final Set<UUID> viewers = ConcurrentHashMap.newKeySet();

    // Live behaviour state, confined to the main thread; available/busyMessage are read from the
    // interaction dispatch (also main thread) but kept volatile for safe publication.
    private EntityPose currentPose;
    private boolean seated;
    private boolean moving;
    private int movesSinceSync;
    private volatile boolean available = true;
    private volatile @Nullable Component busyMessage;

    private volatile @Nullable TextureProperty skin;
    private volatile boolean warnedMissingWorld;

    // The distance check only ever compares world identity, so the resolved UID is cached instead of
    // the World: it survives an unload/reload of the same world and holds no reference to a dead one.
    // Only a successful resolution is cached, so a world that loads later is still picked up.
    private volatile @Nullable UUID targetWorldUid;

    private @Nullable NpcChunkKey currentChunk;
    private @Nullable BiConsumer<NpcEntity, NpcChunkKey> chunkChangeListener;

    public NpcEntity(NpcDefinition definition, EntityType entityType, int entityId, UUID uuid,
                     String dimension, double x, double y, double z, float yaw, float pitch,
                     @Nullable MovementSpec movement, @Nullable Schedule schedule,
                     double eyeHeight, Logger logger) {
        this(definition, entityType, entityId, uuid, dimension, x, y, z, yaw, pitch,
                movement, schedule, eyeHeight, logger,
                definition.isPlayer() && definition.name() != null ? SpigotReflectionUtil.generateEntityId() : -1,
                schedule != null ? SpigotReflectionUtil.generateEntityId() : -1);
    }

    /**
     * Test-friendly constructor that accepts the derived entity ids directly.
     */
    NpcEntity(NpcDefinition definition, EntityType entityType, int entityId, UUID uuid,
              String dimension, double x, double y, double z, float yaw, float pitch,
              @Nullable MovementSpec movement, @Nullable Schedule schedule,
              double eyeHeight, Logger logger, int nameEntityId, int seatEntityId) {
        this.definition = definition;
        this.entityType = entityType;
        this.entityId = entityId;
        this.hologramName = definition.isPlayer() && definition.name() != null;
        this.nameEntityId = nameEntityId;
        this.uuid = uuid;
        this.dimension = dimension;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
        this.movement = movement;
        this.schedule = schedule;
        this.seatEntityId = seatEntityId;
        this.profileName = deriveProfileName(definition.id(), entityId);
        this.teamName = "npc-" + Long.toString(Integer.toUnsignedLong(entityId), 36);
        this.eyeHeight = eyeHeight;
        this.equipment = buildEquipment(definition);
        this.currentPose = definition.pose();
        this.moving = movement != null;
        this.swingOnInteract = definition.swingOnInteract();
        this.logger = logger;
    }

    public String npcId() {
        return definition.id();
    }

    public boolean looksAtPlayers() {
        return definition.lookAtPlayers();
    }

    public int entityId() {
        return entityId;
    }

    public Set<UUID> viewers() {
        return viewers;
    }

    /** @return the dimension this NPC is placed in, as authored on the placement */
    public String dimension() {
        return dimension;
    }

    public double x() {
        return x;
    }

    public double y() {
        return y;
    }

    public double z() {
        return z;
    }

    /** @return this instance's route, or null if it stays put */
    public @Nullable MovementSpec movement() {
        return movement;
    }

    /** @return this instance's daily schedule, or null if unscheduled */
    public @Nullable Schedule schedule() {
        return schedule;
    }

    /** @return true if this instance is driven by a schedule */
    public boolean hasSchedule() {
        return schedule != null;
    }

    /** @return true while the NPC is walking, so the look task leaves its facing alone */
    public boolean isMoving() {
        return moving;
    }

    /** @return true if the NPC is open to interaction right now (always true when unscheduled) */
    public boolean isAvailable() {
        return available;
    }

    /** @return the action-bar message to show when interacted while unavailable, or null */
    public @Nullable Component busyMessage() {
        return busyMessage;
    }

    /** Records whether the NPC is currently walking. Main thread. */
    public void setMoving(boolean moving) {
        this.moving = moving;
    }

    /** Sets interaction availability and the message shown when interacted while unavailable. Main thread. */
    public void setAvailability(boolean available, @Nullable Component busyMessage) {
        this.available = available;
        this.busyMessage = busyMessage;
    }

    /**
     * Registers a listener that is invoked on the main thread whenever this NPC crosses
     * a chunk boundary. The listener receives the NPC and its new chunk key.
     */
    public void setChunkChangeListener(BiConsumer<NpcEntity, NpcChunkKey> listener) {
        this.chunkChangeListener = listener;
        this.currentChunk = currentChunkKey();
    }

    private NpcChunkKey currentChunkKey() {
        return NpcChunkKey.from(dimension, x, z);
    }

    /** Notifies the chunk listener if the live position has crossed into a new chunk. */
    private void updateChunk() {
        NpcChunkKey newChunk = currentChunkKey();
        if (chunkChangeListener != null && currentChunk != null && !currentChunk.equals(newChunk)) {
            chunkChangeListener.accept(this, newChunk);
            currentChunk = newChunk;
        } else if (currentChunk == null) {
            currentChunk = newChunk;
        }
    }

    /**
     * Sets the NPC's position, pose, and behaviour state without sending packets, for
     * pre-positioning to its active schedule segment before any viewer is spawned. Re-indexes
     * the NPC if the new position falls in another chunk. Main thread.
     */
    public void initState(double nx, double ny, double nz, float nYaw,
                          EntityPose pose, boolean available, boolean moving) {
        this.x = nx;
        this.y = ny;
        this.z = nz;
        this.yaw = nYaw;
        this.currentPose = pose;
        this.available = available;
        this.moving = moving;
        updateChunk();
    }

    /** Sets the resolved skin; takes effect on the next spawn for a viewer. */
    public void applySkin(TextureProperty texture) {
        this.skin = texture;
    }

    /** @return true if the player is in the NPC's dimension and within {@code rangeSq} blocks squared */
    public boolean inRangeOf(Player player, double rangeSq) {
        if (!inTargetWorld(player)) return false;
        double dx = player.getX() - x;
        double dy = player.getY() - y;
        double dz = player.getZ() - z;
        return dx * dx + dy * dy + dz * dz <= rangeSq;
    }

    private boolean inTargetWorld(Player player) {
        UUID target = targetWorldUid;
        if (target != null) return player.getWorld().getUID().equals(target);

        World world = resolveWorld(dimension);
        if (world == null) {
            if (!warnedMissingWorld) {
                warnedMissingWorld = true;
                logger.warning("NPC '" + definition.id() + "' placement references dimension '"
                        + dimension + "', which does not resolve to a loaded world.");
            }
            return false;
        }
        warnedMissingWorld = false;
        targetWorldUid = world.getUID();
        return player.getWorld().getUID().equals(targetWorldUid);
    }

    /**
     * Resolves a placement dimension to a loaded world: a {@code sylphian:} key first, then a
     * plain world name.
     *
     * @param dimension the dimension as authored on a placement
     * @return the loaded world, or null if none matches
     */
    public static @Nullable World resolveWorld(String dimension) {
        try {
            World world = Bukkit.getWorld(new NamespacedKey("sylphian", dimension));
            if (world != null) return world;
        } catch (IllegalArgumentException ignored) {
            // not a valid dimension key; fall back to a plain world name
        }
        return Bukkit.getWorld(dimension);
    }

    /** Sends the spawn (and profile, for player NPCs) to a viewer and records them. */
    public void spawnFor(Player player) {
        if (definition.isPlayer()) {
            UserProfile profile = new UserProfile(uuid, profileName);
            TextureProperty texture = skin;
            if (texture != null) {
                profile.setTextureProperties(List.of(texture));
            }
            WrapperPlayServerPlayerInfoUpdate.PlayerInfo info = new WrapperPlayServerPlayerInfoUpdate.PlayerInfo(
                    profile, false, 0, GameMode.SURVIVAL, null, null);
            send(player, new WrapperPlayServerPlayerInfoUpdate(
                    EnumSet.of(WrapperPlayServerPlayerInfoUpdate.Action.ADD_PLAYER,
                            WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_LISTED),
                    info));
            sendNameHidingTeam(player);
        }

        Location location = new Location(x, y, z, yaw, pitch);
        send(player, new WrapperPlayServerSpawnEntity(entityId, uuid, entityType, location, yaw, 0, Vector3d.zero()));
        sendMetadata(player);
        if (!equipment.isEmpty()) {
            send(player, new WrapperPlayServerEntityEquipment(entityId, equipment));
        }
        if (hologramName) spawnHologram(player);
        if (seated) spawnSeatFor(player);
        viewers.add(player.getUniqueId());
    }

    /** Removes the NPC from a viewer's client and drops them from the viewer set. */
    public void despawnFor(Player player) {
        send(player, new WrapperPlayServerDestroyEntities(destroyIds()));
        if (definition.isPlayer()) {
            send(player, new WrapperPlayServerTeams(teamName,
                    WrapperPlayServerTeams.TeamMode.REMOVE, (WrapperPlayServerTeams.ScoreBoardTeamInfo) null));
            send(player, new WrapperPlayServerPlayerInfoRemove(uuid));
        }
        viewers.remove(player.getUniqueId());
    }

    /** Drops a viewer without sending packets (used when they disconnect). */
    public void forgetViewer(UUID playerId) {
        viewers.remove(playerId);
    }

    /** @return the NPC's live position as a Bukkit location, or null if its world is unloaded */
    public org.bukkit.@Nullable Location bukkitLocation() {
        World world = resolveWorld(dimension);
        return world == null ? null : new org.bukkit.Location(world, x, y, z);
    }

    /**
     * Moves the NPC to a new position for every current viewer and updates the stored live pose.
     * A short hop sends a relative-move packet the client interpolates; a hop beyond the
     * relative-move range, or every {@code MOVES_PER_RESYNC}th hop, sends an absolute teleport
     * instead. The name hologram follows on its own, as a passenger of the NPC. Main thread.
     *
     * @param nx   the new x
     * @param ny   the new y
     * @param nz   the new z
     * @param nYaw the new body yaw, typically the direction of travel
     */
    public void moveTo(double nx, double ny, double nz, float nYaw) {
        double dx = nx - x;
        double dy = ny - y;
        double dz = nz - z;
        movesSinceSync++;
        boolean relative = movesSinceSync < MOVES_PER_RESYNC
                && Math.abs(dx) < MAX_RELATIVE_MOVE
                && Math.abs(dy) < MAX_RELATIVE_MOVE
                && Math.abs(dz) < MAX_RELATIVE_MOVE;
        if (!relative) movesSinceSync = 0;
        this.x = nx;
        this.y = ny;
        this.z = nz;
        this.yaw = nYaw;

        updateChunk();

        for (UUID viewerId : viewers) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer == null) continue;
            if (relative) {
                send(viewer, new WrapperPlayServerEntityRelativeMoveAndRotation(entityId, dx, dy, dz, nYaw, pitch, true));
                send(viewer, new WrapperPlayServerEntityHeadLook(entityId, nYaw));
            } else {
                send(viewer, new WrapperPlayServerEntityTeleport(entityId, new Location(x, y, z, nYaw, pitch), true));
            }
        }
    }

    /**
     * Snaps every viewer's client to the NPC's authoritative position with an absolute teleport,
     * clearing any drift accumulated from quantised relative moves. Call it when the position
     * becomes long-lived, so a rendered body cannot sit away from where it is clickable. Main thread.
     */
    public void syncPosition() {
        movesSinceSync = 0;
        for (UUID viewerId : viewers) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer != null) {
                send(viewer, new WrapperPlayServerEntityTeleport(entityId, new Location(x, y, z, yaw, pitch), true));
            }
        }
    }

    /** Rotates the NPC to face the given viewer, per that viewer's client. */
    public void lookAt(Player viewer) {
        double dx = viewer.getX() - x;
        double dy = viewer.getEyeLocation().getY() - (y + eyeHeight);
        double dz = viewer.getZ() - z;
        double flatDistance = Math.sqrt(dx * dx + dz * dz);
        float newYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float newPitch = (float) -Math.toDegrees(Math.atan2(dy, flatDistance));
        send(viewer, new WrapperPlayServerEntityRotation(entityId, newYaw, newPitch, true));
        send(viewer, new WrapperPlayServerEntityHeadLook(entityId, newYaw));
    }

    /** Swings the NPC's main arm for every current viewer, if this NPC swings on interaction. */
    public void swingArm() {
        if (!swingOnInteract) return;
        for (UUID viewerId : viewers) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer != null) {
                send(viewer, new WrapperPlayServerEntityAnimation(entityId, EntityAnimationType.SWING_MAIN_ARM));
            }
        }
    }

    /**
     * Player models enable all skin overlays and carry their name on a hologram, since a
     * player entity renders its GameProfile name and ignores custom-name metadata; other
     * types use custom-name. The current pose is appended when it is not STANDING.
     */
    private void sendMetadata(Player player) {
        List<EntityData<?>> data = new ArrayList<>();
        if (definition.isPlayer()) {
            data.add(new EntityData<>(SKIN_PARTS_INDEX, EntityDataTypes.BYTE, ALL_SKIN_PARTS));
        } else if (definition.name() != null) {
            data.add(new EntityData<>(2, EntityDataTypes.OPTIONAL_ADV_COMPONENT, Optional.of(definition.name())));
            data.add(new EntityData<>(3, EntityDataTypes.BOOLEAN, true));
        }
        if (currentPose != EntityPose.STANDING) {
            data.addAll(poseData(currentPose));
        }
        if (data.isEmpty()) return;
        send(player, new WrapperPlayServerEntityMetadata(entityId, data));
    }

    /** Changes the NPC's pose for every viewer and remembers it for later spawns. Main thread. */
    public void applyPose(EntityPose pose) {
        this.currentPose = pose;
        for (UUID viewerId : viewers) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer != null) {
                send(viewer, new WrapperPlayServerEntityMetadata(entityId, poseData(pose)));
            }
        }
    }

    /** Rotates the NPC's body and head to a fixed yaw for every viewer. Main thread. */
    public void face(float newYaw) {
        this.yaw = newYaw;
        for (UUID viewerId : viewers) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer != null) {
                send(viewer, new WrapperPlayServerEntityRotation(entityId, newYaw, pitch, true));
                send(viewer, new WrapperPlayServerEntityHeadLook(entityId, newYaw));
            }
        }
    }

    /** Seats the NPC by mounting it on an invisible marker seat for every viewer. Main thread. */
    public void sit() {
        if (seatEntityId < 0 || seated) return;
        seated = true;
        for (UUID viewerId : viewers) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer != null) spawnSeatFor(viewer);
        }
    }

    /** Dismounts the NPC and removes the seat for every viewer, if seated. Main thread. */
    public void stand() {
        if (!seated) return;
        seated = false;
        for (UUID viewerId : viewers) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer != null) {
                send(viewer, new WrapperPlayServerDestroyEntities(seatEntityId));
            }
        }
    }

    private static List<EntityData<?>> poseData(EntityPose pose) {
        List<EntityData<?>> data = new ArrayList<>(2);
        byte flags = pose == EntityPose.CROUCHING ? SNEAKING_FLAG : 0;
        data.add(new EntityData<>(ENTITY_FLAGS_INDEX, EntityDataTypes.BYTE, flags));
        data.add(new EntityData<>(POSE_INDEX, EntityDataTypes.ENTITY_POSE, pose));
        return data;
    }

    private void spawnSeatFor(Player player) {
        Location seat = new Location(x, y + SEAT_Y_OFFSET, z, 0f, 0f);
        send(player, new WrapperPlayServerSpawnEntity(
                seatEntityId, UUID.randomUUID(), EntityTypes.ARMOR_STAND, seat, 0f, 0, Vector3d.zero()));
        List<EntityData<?>> data = new ArrayList<>(2);
        data.add(new EntityData<>(ENTITY_FLAGS_INDEX, EntityDataTypes.BYTE, INVISIBLE_FLAG));
        data.add(new EntityData<>(ARMORSTAND_FLAGS_INDEX, EntityDataTypes.BYTE, ARMORSTAND_MARKER));
        send(player, new WrapperPlayServerEntityMetadata(seatEntityId, data));
        send(player, new WrapperPlayServerSetPassengers(seatEntityId, new int[]{entityId}));
    }

    /** @return the client entity ids to destroy for this NPC: body, plus name and seat when present */
    private int[] destroyIds() {
        int count = 1 + (hologramName ? 1 : 0) + (seated ? 1 : 0);
        int[] ids = new int[count];
        int i = 0;
        ids[i++] = entityId;
        if (hologramName) ids[i++] = nameEntityId;
        if (seated) ids[i] = seatEntityId;
        return ids;
    }

    private void spawnHologram(Player player) {
        Location location = new Location(x, y, z, 0f, 0f);
        send(player, new WrapperPlayServerSpawnEntity(
                nameEntityId, UUID.randomUUID(), EntityTypes.TEXT_DISPLAY, location, 0f, 0, Vector3d.zero()));
        List<EntityData<?>> data = new ArrayList<>();
        data.add(new EntityData<>(DISPLAY_TELEPORT_DURATION_INDEX, EntityDataTypes.INT, TELEPORT_DURATION_TICKS));
        data.add(new EntityData<>(DISPLAY_TRANSLATION_INDEX, EntityDataTypes.VECTOR3F,
                new Vector3f(0f, NAME_TRANSLATION_Y, 0f)));
        data.add(new EntityData<>(DISPLAY_BILLBOARD_INDEX, EntityDataTypes.BYTE, BILLBOARD_VERTICAL));
        data.add(new EntityData<>(TEXT_DISPLAY_TEXT_INDEX, EntityDataTypes.ADV_COMPONENT, definition.name()));
        send(player, new WrapperPlayServerEntityMetadata(nameEntityId, data));
        send(player, new WrapperPlayServerSetPassengers(entityId, new int[]{nameEntityId}));
    }

    /** Hides the vanilla GameProfile name via a NEVER-nametag team, so only the hologram name shows. */
    private void sendNameHidingTeam(Player player) {
        WrapperPlayServerTeams.ScoreBoardTeamInfo info = new WrapperPlayServerTeams.ScoreBoardTeamInfo(
                Component.empty(), Component.empty(), Component.empty(),
                WrapperPlayServerTeams.NameTagVisibility.NEVER,
                WrapperPlayServerTeams.CollisionRule.NEVER,
                NamedTextColor.WHITE,
                WrapperPlayServerTeams.OptionData.NONE);
        send(player, new WrapperPlayServerTeams(teamName,
                WrapperPlayServerTeams.TeamMode.CREATE, info, profileName));
    }

    private static void send(Player player, PacketWrapper<?> packet) {
        PacketEvents.getAPI().getPlayerManager().sendPacket(player, packet);
    }

    private static List<Equipment> buildEquipment(NpcDefinition definition) {
        if (definition.equipment().isEmpty()) return List.of();
        List<Equipment> built = new ArrayList<>(definition.equipment().size());
        definition.equipment().forEach((slot, item) -> {
            EquipmentSlot packetSlot = toPacketSlot(slot);
            if (packetSlot != null) {
                ItemStack stack = SpigotConversionUtil.fromBukkitItemStack(item);
                built.add(new Equipment(packetSlot, stack));
            }
        });
        return List.copyOf(built);
    }

    private static @Nullable EquipmentSlot toPacketSlot(org.bukkit.inventory.EquipmentSlot slot) {
        return switch (slot) {
            case HAND -> EquipmentSlot.MAIN_HAND;
            case OFF_HAND -> EquipmentSlot.OFF_HAND;
            case FEET -> EquipmentSlot.BOOTS;
            case LEGS -> EquipmentSlot.LEGGINGS;
            case CHEST -> EquipmentSlot.CHEST_PLATE;
            case HEAD -> EquipmentSlot.HELMET;
            default -> null;
        };
    }

    /** Derives a fake player's profile name from the NPC id, unique per entity, capped at 16 chars. */
    private static String deriveProfileName(String npcId, int entityId) {
        String cleaned = npcId.replaceAll("[^a-zA-Z0-9_]", "_");
        if (cleaned.isEmpty()) cleaned = "NPC";
        String suffix = "_" + Long.toString(Integer.toUnsignedLong(entityId), 36);
        int maxBase = Math.max(1, 16 - suffix.length());
        if (cleaned.length() > maxBase) cleaned = cleaned.substring(0, maxBase);
        return cleaned + suffix;
    }
}
