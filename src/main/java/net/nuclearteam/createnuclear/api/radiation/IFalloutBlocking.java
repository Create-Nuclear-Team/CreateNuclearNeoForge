package net.nuclearteam.createnuclear.api.radiation;

/**
 * How the walls around an entity reduce the radiation rate of an explosion zone (fallout).
 * <p>
 * The walls are the last blocks on the line from the entity to the centre of the explosion
 * ({@code explosion_zone_wall_depth} of the server config); {@code blocked} is the sum of their blocking values.
 * Each zone is computed on its own line, and the results are combined like the gas ({@code gas_overlap_mode}).
 * <p>
 * One model is active for the whole game. How a mod picks or adds one is not decided yet: for now, only Create
 * Nuclear's own models exist.
 * <p>
 * Called on the server thread, every tick and for every entity inside a zone: keep it a plain computation, with no
 * state and no access to the level.
 */
@FunctionalInterface
public interface IFalloutBlocking {
    /**
     * Rate left behind the walls.
     *
     * @param rate     rate of the zone at this position without walls ({@code strength × proximity(distance, radius)})
     * @param distance horizontal distance from the centre of the zone, in blocks
     * @param radius   radius of the zone, in blocks
     * @param strength strength of the zone: its rate at the centre, in the unit of the blocking values
     * @param blocked  sum of the blocking values crossed, 0 without walls; may reach or exceed {@code strength}
     * @return rate behind the walls, between 0 and {@code rate}. The caller clamps the result to that range anyway,
     *         so a model that goes out of it cannot give more than the rate without walls, nor a negative rate
     */
    double apply(double rate, double distance, int radius, double strength, double blocked);
}
