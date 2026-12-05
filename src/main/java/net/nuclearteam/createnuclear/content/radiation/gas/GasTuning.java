package net.nuclearteam.createnuclear.content.radiation.gas;

/**
 * Balancing values of the radioactive gas, for developers only (in code, no config file).
 * <p>
 * Each constant is a complete preset; {@link #ACTIVE} is the one used by the game.
 * To try other values: add a preset, change {@link #ACTIVE}, restart the game
 * (hot swap does not recreate the constants of an already loaded enum), then compare with
 * {@code /cn radiationGas profile <strength>}.
 * <p>
 * Whatever server admins should be able to tune will move to the config in task 3 (balancing).
 */
public enum GasTuning {
    /** Current values. */
    DEFAULT(1.0, 0.06, 4.0);
    // Example of a preset to compare:
    // SOFT(1.0, 0.04, 2.5);

    /** Preset used by the game. A static field referencing a constant is allowed: constants are created first. */
    public static final GasTuning ACTIVE = DEFAULT;

    /** Range in blocks per point of strength: strength 15 × 1.0 => 15 blocks (see {@link RadiationCloud#rangeFor}). */
    public final double rangePerStrength;
    /** Falloff per block of distance: concentration / (1 + falloff × distance) (see {@link RadiationCloud#concentrationAt}). */
    public final double falloff;
    /**
     * Shape of the exposure curve: the higher, the sharper the rise close to the source
     * (see {@link RadiationGasExposure#exposurePercent}). Must be > 0: the formula divides by {@code e^curve - 1}.
     */
    public final double curve;

    GasTuning(double rangePerStrength, double falloff, double curve) {
        this.rangePerStrength = rangePerStrength;
        this.falloff = falloff;
        this.curve = curve;
    }
}
