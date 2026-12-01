package net.sylphian.minecraft.npcs.render;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Spatial index mapping placed NPCs to their dimension + chunk. Allows visibility
 * queries to iterate only NPCs in chunks near a player instead of every placed NPC.
 */
final class NpcChunkIndex {

    private final Map<NpcChunkKey, List<NpcEntity>> chunkIndex = new HashMap<>();
    private final Map<NpcEntity, NpcChunkKey> entityChunks = new HashMap<>();

    /** Adds an entity at its current position. Idempotent if already indexed. */
    void add(NpcEntity entity) {
        NpcChunkKey newChunk = NpcChunkKey.from(entity.dimension(), entity.x(), entity.z());
        NpcChunkKey oldChunk = entityChunks.get(entity);
        if (oldChunk != null && oldChunk.equals(newChunk)) return;
        if (oldChunk != null) removeFromChunk(entity, oldChunk);
        chunkIndex.computeIfAbsent(newChunk, k -> new ArrayList<>()).add(entity);
        entityChunks.put(entity, newChunk);
    }

    /** Updates an entity's chunk after it has moved. */
    void move(NpcEntity entity, NpcChunkKey newChunk) {
        NpcChunkKey oldChunk = entityChunks.get(entity);
        if (oldChunk != null && oldChunk.equals(newChunk)) return;
        if (oldChunk != null) removeFromChunk(entity, oldChunk);
        chunkIndex.computeIfAbsent(newChunk, k -> new ArrayList<>()).add(entity);
        entityChunks.put(entity, newChunk);
    }

    /** Removes an entity from the index. */
    void remove(NpcEntity entity) {
        NpcChunkKey oldChunk = entityChunks.remove(entity);
        if (oldChunk != null) removeFromChunk(entity, oldChunk);
    }

    /** Clears the index. */
    void clear() {
        chunkIndex.clear();
        entityChunks.clear();
    }

    /**
     * Iterates every entity in chunks within {@code chunkRadius} of the center chunk.
     *
     * @param dimension    the dimension to query
     * @param centerChunkX the center chunk X
     * @param centerChunkZ the center chunk Z
     * @param chunkRadius  the radius in chunks
     * @param action       the action to apply to each entity
     */
    void forEachInRange(String dimension, int centerChunkX, int centerChunkZ,
                        int chunkRadius, Consumer<NpcEntity> action) {
        for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
            for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
                List<NpcEntity> bucket = chunkIndex.get(new NpcChunkKey(dimension, centerChunkX + dx, centerChunkZ + dz));
                if (bucket == null) continue;
                for (NpcEntity entity : bucket) {
                    action.accept(entity);
                }
            }
        }
    }

    /** @return the entities in the given chunk, or an empty list if none */
    List<NpcEntity> entitiesInChunk(String dimension, int chunkX, int chunkZ) {
        List<NpcEntity> bucket = chunkIndex.get(new NpcChunkKey(dimension, chunkX, chunkZ));
        return bucket == null ? List.of() : List.copyOf(bucket);
    }

    private void removeFromChunk(NpcEntity entity, NpcChunkKey key) {
        List<NpcEntity> bucket = chunkIndex.get(key);
        if (bucket != null) {
            bucket.remove(entity);
            if (bucket.isEmpty()) chunkIndex.remove(key);
        }
    }
}
