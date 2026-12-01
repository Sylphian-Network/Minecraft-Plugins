package net.sylphian.minecraft.npcs.config;

import java.util.List;

/**
 * A placed NPC's movement behaviour. Route movement walks {@code waypoints} in order at
 * {@code speed} blocks per second, looping back to the first when {@code loop} is set.
 * Requires at least two waypoints; a placement with fewer stays still.
 *
 * @param type      the movement style (only {@link MovementType#ROUTE} today)
 * @param speed     travel speed in blocks per second
 * @param loop      whether the route returns to its first waypoint after the last
 * @param waypoints the ordered absolute points, in the placement's dimension
 */
public record MovementSpec(MovementType type, double speed, boolean loop, List<Waypoint> waypoints) {}
