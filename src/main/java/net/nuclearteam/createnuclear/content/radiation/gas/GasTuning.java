package net.nuclearteam.createnuclear.content.radiation.gas;

import net.nuclearteam.createnuclear.content.radiation.RadiationProximity;

/**
 * Balancing values of the radioactive gas, for developers only (in code, no config file).
 * <p>
 * Each constant is a complete preset; {@link #ACTIVE} is the one used by the game.
 * To try other values: add a preset, change {@link #ACTIVE}, restart the game
 * (hot swap does not recreate the constants of an already loaded enum), then compare with
 * {@code /cn radiation gas profile <strength>}.
 * <p>
 * None of these values is exposed to server admins: the curve and the range are shared by every source, so
 * changing them rebalances the whole radiation system.
 */
public enum GasTuning {
    /** Current values: reference curve (1/10 at the edge, 3/10 halfway, 8/10 at 3/10). */
    DEFAULT(1.0, RadiationProximity.DEFAULT);
    // Example of a preset to compare (gentler rise, higher edge):
    // SOFT(1.0, new RadiationProximity(0.2, 8.0, 0.45));

    /** Preset used by the game. A static field referencing a constant is allowed: constants are created first. */
    public static final GasTuning ACTIVE = DEFAULT;

    /** Range in blocks per point of strength: strength 15 × 1.0 => 15 blocks (see {@link RadiationCloud#rangeFor}). */
    public final double rangePerStrength;
    /** Share of the strength received depending on the distance (see {@link RadiationCloud#concentrationAt}). */
    public final RadiationProximity proximity;

    GasTuning(double rangePerStrength, RadiationProximity proximity) {
        this.rangePerStrength = rangePerStrength;
        this.proximity = proximity;
    }
}
