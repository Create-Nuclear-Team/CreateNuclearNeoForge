package net.nuclearteam.createnuclear.content.radiation;

/**
 * Proximity curve shared by every spatial radiation source (gas today; irradiated entities and
 * explosion zones in task 2 / task 5): the share of a source's strength received at a given distance.
 * <p>
 * Sigmoid over {@code x = distance / range} (0 at the source, 1 at the edge):
 * <pre>
 * proximity = floor + (1 - floor) / (1 + e^(steepness × (x - center)))
 * </pre>
 * and 0 beyond the range. The curve stays low over most of the area and rises very fast close to the
 * source. Reference values, {@link #DEFAULT} with a range of 10:
 * <pre>
 * distance   0     3     5     8     10    11
 * proximity  0.99  0.80  0.30  0.11  0.10  0
 * </pre>
 * Pure computation (no level, no entity): also used by the {@code /cn radiation gas profile} command.
 *
 * @param floor     value at the edge of the range (0..1): the area does not fade to zero before its edge
 * @param steepness how sharp the rise is around {@code center}; the higher, the more sudden. Must be > 0
 * @param center    where the rise happens, as a fraction of the range (0..1)
 */
public record RadiationProximity(double floor, double steepness, double center) {
    /** 1/10 of the maximum at the edge, 3/10 halfway, 8/10 at 3/10 of the range. */
    public static final RadiationProximity DEFAULT = new RadiationProximity(0.1, 12.5, 0.4);

    /**
     * @param distance distance to the source, in blocks (effective distance for the gas: detours included)
     * @param range    size of the area, in blocks; 0 or less = no area
     * @return share of the strength received, 0..1; 0 beyond {@code range}
     */
    public double at(double distance, double range) {
        if (range <= 0 || distance > range) return 0;
        double x = Math.max(0, distance) / range;
        return floor + (1 - floor) / (1 + Math.exp(steepness * (x - center)));
    }
}
