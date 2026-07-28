package net.sylphian.minecraft.npcs.render;

/**
 * Identifies a 16x16 chunk in a specific dimension. Used by {@link NpcRenderer}
 * to build a spatial index of placed NPCs.
 */
record NpcChunkKey(String dimension, int chunkX, int chunkZ) {

    /**
     * Computes the chunk key for a position in the given dimension.
     *
     * @param dimension the dimension string as authored on the placement
     * @param x         the world x coordinate
     * @param z         the world z coordinate
     * @return the chunk key containing the position
     */
    static NpcChunkKey from(String dimension, double x, double z) {
        return new NpcChunkKey(dimension, (int) Math.floor(x / 16.0), (int) Math.floor(z / 16.0));
    }
}
