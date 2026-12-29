package net.nuclearteam.createnuclear.content.radiation;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.nuclearteam.createnuclear.content.radiation.capability.RadiationCapability;
import net.nuclearteam.createnuclear.content.radiation.gas.GasTuning;
import net.nuclearteam.createnuclear.content.radiation.telemetry.ContagionTelemetry;
import net.nuclearteam.createnuclear.content.radiation.telemetry.RadiationTelemetry;
import net.nuclearteam.createnuclear.infrastructure.config.CNConfigs;

/**
 * An irradiated entity as a radiation source.
 * <p>
 * Any entity with an accumulated dose emits, according to its Radiation level {@code n} (I = 1 ... IV = 4, from
 * {@link RadiationCapability#getAmplifier}): strength {@code entity_source_strength_per_level × n}, range
 * {@code entity_source_range_per_level × n} blocks. A neighbour at distance {@code d} receives the rate
 * {@code strength × proximity(d, range)}, with the same sigmoid curve as the gas ({@link GasTuning#proximity}).
 * The level comes from the dose only, not from the effect: a protected carrier (anti-radiation suit, iodine) and the
 * mod's mutants (tag {@code irradiated_immune}, no effect) still emit.
 * <p>
 * Computed directly from the distance every {@link #EMISSION_INTERVAL} ticks: no gas propagation, the source moves.
 * Nothing is saved: the source lives and disappears with the entity's dose. The rate is passed to
 * {@link RadiationCapability#applyEntityContagion}, which combines the carriers (max or sum, like the gas) and
 * applies the contagion cap.
 * <p>
 * Walls block it: the blocking values ({@link RadiationBlocking}) of the blocks crossed by the straight
 * ray from the carrier to the target are subtracted from the strength, and the range shrinks in proportion
 * (same model as the gas, see {@link #rateAt(int, double, double)}).
 */
public final class EntityRadiationSource {
    /** Ticks between two emissions of a carrier. Carriers are spread over the interval by entity id. */
    public static final int EMISSION_INTERVAL = 10;

    private EntityRadiationSource() {}

    /** @return the Radiation level (1 = Radiation I) matching an accumulated dose, 0 if none */
    public static int level(double dose) {
        int amp = RadiationCapability.getAmplifier(dose);
        return amp < 0 ? 0 : amp + 1;
    }

    /** @return strength of a carrier of this level: {@code entity_source_strength_per_level × level} */
    public static double strength(int level) {
        return CNConfigs.server().radiation.entitySourceStrengthPerLevel.get() * level;
    }

    /** @return range in blocks of a carrier of this level, with nothing in between: {@code entity_source_range_per_level × level} */
    public static double range(int level) {
        return CNConfigs.server().radiation.entitySourceRangePerLevel.get() * level;
    }

    /**
     * Rate received at {@code distance} blocks from a carrier of the given level, with nothing in between,
     * before the target's resistance.
     *
     * @return 0 beyond the range
     */
    public static double rateAt(int level, double distance) {
        return rateAt(level, distance, 0);
    }

    /**
     * Rate received at {@code distance} blocks from a carrier of the given level, behind walls that remove
     * {@code blocked} strength, before the target's resistance. The strength left acts as a weaker carrier,
     * with a range shrunk in the same proportion ({@code R' = range × remaining / strength}): same model as
     * the gas ({@code RadiationCloud#concentrationBehind}).
     *
     * @param blocked sum of the blocking values crossed by the ray, see {@link #blockingBetween}
     * @return 0 if nothing is left behind the walls, or beyond the remaining range
     */
    public static double rateAt(int level, double distance, double blocked) {
        if (level <= 0) return 0;
        double strength = strength(level);
        double range = range(level);
        double remaining = strength - blocked;
        if (range <= 0 || remaining <= 0) return 0;
        // R': same range per point of strength as the carrier, applied to the strength left
        double remainingRange = range * remaining / strength;
        return remaining * GasTuning.ACTIVE.proximity.at(distance, remainingRange);
    }

    /**
     * Sum of the blocking values of the blocks crossed by the segment {@code from → to}, with the vanilla
     * block traversal (every block the segment goes through). The block containing {@code from} is skipped,
     * like the source block for the gas; the block of the target counts.
     * Stops as soon as {@code max} is reached: nothing goes through beyond.
     *
     * @param max strength of the carrier: past it, the exact sum does not matter
     * @return the sum, at most around {@code max}; {@code max} if the ray reaches an unloaded block
     */
    public static double blockingBetween(Level level, Vec3 from, Vec3 to, double max) {
        BlockPos start = BlockPos.containing(from);
        double[] total = {0}; // modified inside the lambda
        return BlockGetter.traverseBlocks(from, to, level, (world, pos) -> {
            if (pos.equals(start)) return null;              // the carrier's own block
            if (!world.isLoaded(pos)) return max;            // never load a chunk for a ray: fully blocked
            total[0] += RadiationBlocking.of(world.getBlockState(pos));
            return total[0] >= max ? total[0] : null;        // null = keep going
        }, world -> total[0]);                               // end of the segment reached
    }

    /** @return {@code true} on the tick where this carrier emits (one tick out of {@link #EMISSION_INTERVAL}) */
    public static boolean shouldEmit(LivingEntity carrier) {
        return Math.floorMod(carrier.level().getGameTime() + carrier.getId(), EMISSION_INTERVAL) == 0;
    }

    /**
     * Sends the carrier's contagion to every living entity in range, through the walls on the way
     * ({@link #blockingBetween}). Called by {@code RadiationCapability.tickRadiation} on the emission tick,
     * server side, for carriers with a dose.
     */
    public static void emit(LivingEntity carrier, double dose) {
        int level = level(dose);
        if (level <= 0) return;
        double range = range(level);
        if (range <= 0) return;

        double strength = strength(level);
        if (strength <= 0) return;
        Level world = carrier.level();
        Vec3 from = carrier.getBoundingBox().getCenter();
        AABB box = carrier.getBoundingBox().inflate(range);
        for (LivingEntity target : world.getEntitiesOfClass(LivingEntity.class, box,
                target -> target != carrier && target.isAlive())) {
            // Distance between the feet, as before walls: no balance change without walls
            double distance = carrier.position().distanceTo(target.position());
            // Corners of the box: out of range even without walls, no need for a ray
            if (distance > range) continue;
            // Ray between the centres of the bounding boxes: a wall at feet level does not hide a whole mob
            double blocked = blockingBetween(world, from, target.getBoundingBox().getCenter(), strength);
            double rate = rateAt(level, distance, blocked);
            if (rate > 0) RadiationCapability.applyEntityContagion(target, rate, carrier, blocked);
            // In range but nothing left after the walls (R' shorter than the distance): counted by the telemetry to see how often walls stop a ray
            else if (RadiationTelemetry.isRecording()) ContagionTelemetry.onEntityBlocked(blocked);
        }
    }
}
