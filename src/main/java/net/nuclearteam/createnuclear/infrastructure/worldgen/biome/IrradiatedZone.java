package net.nuclearteam.createnuclear.infrastructure.worldgen.biome;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.nuclearteam.createnuclear.content.radiation.gas.GasTuning;

/**
 * Area irradiated by an explosion: the closer to the centre, the higher the radiation rate.
 * No block is placed; saved by {@link PersistentIrradiatedZones}.
 *
 * @param center    centre of the explosion
 * @param radius    radius of the area, in blocks (same as the biome change)
 * @param strength  strength of the zone: radiation rate at the centre (see {@link #rateAt})
 * @param createdAt game time of the explosion, for the evolution over time (not used yet)
 */
public record IrradiatedZone(BlockPos center, int radius, double strength, long createdAt) {
    /**
     * Strength of a new zone (dev value). With a floor of 0.1 at the edge of the curve, the edge gives 2.5:
     * the rate of the Irradiated Land biome (25 × {@code biome_rate_factor} 0.1).
     */
    public static final double DEFAULT_STRENGTH = 25.0;

    /**
     * Horizontal distance from the centre: like the biome, the zone covers the whole height (the Y of the centre is
     * not used). Shared by {@link #rateAt} and the debug command ({@code /cn radiation info place}).
     */
    public double distanceTo(BlockPos pos) {
        double dx = pos.getX() - center.getX();
        double dz = pos.getZ() - center.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    /**
     * Rate received at this position: {@code strength × proximity(distance / radius)}, same curve as the gas.
     * Horizontal distance: like the biome, the zone covers the whole height. Walls do not block it.
     *
     * @return 0 beyond the radius
     */
    public double rateAt(BlockPos pos) {
        return strength * GasTuning.ACTIVE.proximity.at(distanceTo(pos), radius);
    }

    /** Written by {@link PersistentIrradiatedZones#save}. */
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("center", center.asLong());
        tag.putInt("radius", radius);
        tag.putDouble("strength", strength);
        tag.putLong("created_at", createdAt);

        return tag;
    }

    /** Reads a zone written by {@link #save}. */
    public static IrradiatedZone load(CompoundTag tag) {
        return new IrradiatedZone(BlockPos.of(tag.getLong("center")), tag.getInt("radius"), tag.getDouble("strength"), tag.getLong("created_at"));
    }
}
