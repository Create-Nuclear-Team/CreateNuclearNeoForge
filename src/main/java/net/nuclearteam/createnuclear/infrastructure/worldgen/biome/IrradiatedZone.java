package net.nuclearteam.createnuclear.infrastructure.worldgen.biome;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.nuclearteam.createnuclear.content.radiation.EntityRadiationSource;
import net.nuclearteam.createnuclear.content.radiation.FalloutBlocking;
import net.nuclearteam.createnuclear.content.radiation.gas.GasTuning;

/**
 * Area irradiated by an explosion: the closer to the centre, the higher the radiation rate.
 * No block is placed; saved by {@link PersistentIrradiatedZones}.
 * <p>
 * The walls near an entity reduce the rate ({@link #exposureAt}): only the last blocks on the line from the entity to
 * the centre count ({@code explosion_zone_wall_depth}), so a shelter protects but a distant hill does not.
 *
 * @param center    centre of the explosion. Its Y is not used by the distance, only by the line of the walls
 * @param radius    radius of the area, in blocks (same as the biome change)
 * @param strength  strength of the zone: radiation rate at the centre (see {@link #rateAt}). Taken from
 *                  {@code explosion_zone_strength} of the server config when the zone is created, then saved with it:
 *                  changing the config only affects new explosions
 * @param createdAt game time of the explosion, for the evolution over time (not used yet)
 */
public record IrradiatedZone(BlockPos center, int radius, double strength, long createdAt) {
    /** Below this length, the entity is at the centre: no line, no walls. */
    private static final double MIN_LINE = 1e-6;

    /**
     * Rate of a zone at one position, before and after the walls. Read by the radiation tick and the Geiger
     * ({@link #rate}), and in full by the debug command ({@code /cn radiation info place}).
     *
     * @param open    rate without walls ({@link #rateAt})
     * @param blocked sum of the blocking values crossed on the line to the centre, 0 without walls
     * @param rate    rate behind the walls, between 0 and {@code open}
     */
    public record Exposure(double open, double blocked, double rate) {
        /** Outside the zone. */
        public static final Exposure NONE = new Exposure(0, 0, 0);

        /** No wall on the line: the rate stays the open one. */
        static Exposure open(double open) {
            return new Exposure(open, 0, open);
        }
    }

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
     * Rate at this position without walls: {@code strength × proximity(distance / radius)}, same curve as the gas.
     * Horizontal distance: like the biome, the zone covers the whole height. With the walls: {@link #exposureAt}.
     *
     * @return 0 beyond the radius
     */
    public double rateAt(BlockPos pos) {
        return strength * GasTuning.ACTIVE.proximity.at(distanceTo(pos), radius);
    }

    /**
     * Rate at this position, behind the walls. The line goes from {@code from} to the centre of the explosion, in 3D,
     * and only its first {@code wallDepth} blocks count (the ones around the entity). Their blocking values
     * ({@link EntityRadiationSource#blockingBetween}) go through {@link FalloutBlocking#ACTIVE}.
     * <p>
     * The depth is a length: on a diagonal, the line crosses more blocks than {@code wallDepth} (up to about
     * {@code wallDepth × √3}). The block containing {@code from} does not count. Server side.
     *
     * @param from      where the entity is exposed, usually the centre of its bounding box
     * @param wallDepth {@code explosion_zone_wall_depth}: length of the line that counts, in blocks; 0 = no walls
     * @return {@link Exposure#NONE} beyond the radius
     */
    public Exposure exposureAt(Level level, Vec3 from, int wallDepth) {
        double open = rateAt(BlockPos.containing(from));
        if (open <= 0) return Exposure.NONE;
        if (wallDepth <= 0) return Exposure.open(open);

        Vec3 target = Vec3.atCenterOf(center);
        Vec3 line = target.subtract(from);
        double length = line.length();
        if (length < MIN_LINE) return Exposure.open(open);
        // Only the end of the line next to the entity: stops at the centre when it is closer than the depth
        Vec3 to = length <= wallDepth ? target : from.add(line.scale(wallDepth / length));

        double blocked = EntityRadiationSource.blockingBetween(level, from, to, strength);
        if (blocked <= 0) return Exposure.open(open);

        double rate = FalloutBlocking.ACTIVE.apply(open, distanceTo(BlockPos.containing(from)), radius, strength, blocked);
        // Safety against a model from another mod: never above the open rate, never negative (NaN included)
        rate = rate > 0 ? Math.min(rate, open) : 0;
        return new Exposure(open, blocked, rate);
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
