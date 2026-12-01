package net.sylphian.minecraft.npcs.render;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Reverse index of the per-NPC viewer sets: which NPCs a given player is currently shown.
 * Lets a player's viewed NPCs be reconciled without walking every placed NPC, and without
 * depending on the player's current position. Main thread only.
 */
final class NpcViewerIndex {

    private final Map<UUID, Set<NpcEntity>> viewed = new HashMap<>();

    /** Records that an NPC was spawned for a player. */
    void spawned(UUID playerId, NpcEntity entity) {
        viewed.computeIfAbsent(playerId, id -> new LinkedHashSet<>()).add(entity);
    }

    /** Records that an NPC was despawned for a player. */
    void despawned(UUID playerId, NpcEntity entity) {
        Set<NpcEntity> entities = viewed.get(playerId);
        if (entities == null) return;
        entities.remove(entity);
        if (entities.isEmpty()) viewed.remove(playerId);
    }

    /** Drops everything recorded for a player. */
    void forget(UUID playerId) {
        viewed.remove(playerId);
    }

    /** Clears the index. */
    void clear() {
        viewed.clear();
    }

    /**
     * @param playerId the player to query
     * @return a snapshot of the NPCs the player is shown, safe to iterate while despawning
     */
    Set<NpcEntity> viewedBy(UUID playerId) {
        Set<NpcEntity> entities = viewed.get(playerId);
        return entities == null ? Set.of() : Set.copyOf(entities);
    }
}
