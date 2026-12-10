package net.nuclearteam.createnuclear.content.radiation;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.nuclearteam.createnuclear.content.radiation.capability.RadiationCapability;
import net.nuclearteam.createnuclear.content.radiation.gas.GasTuning;
import net.nuclearteam.createnuclear.infrastructure.config.CNConfigs;

/**
 * An irradiated entity as a radiation source (task 2, part 3).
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
 * Walls do not block it yet: task 4 (block attenuation) plugs in {@link #rateAt}, on the ray from the carrier.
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

    public static double strength(int level) {
        return CNConfigs.server().radiation.entitySourceStrengthPerLevel.get() * level;
    }

    public static double range(int level) {
        return CNConfigs.server().radiation.entitySourceRangePerLevel.get() * level;
    }

    /**
     * Rate received at {@code distance} blocks from a carrier of the given level, before the target's resistance.
     *
     * @return 0 beyond the range
     */
    public static double rateAt(int level, double distance) {
        if (level <= 0) return 0;
        double range = range(level);
        if (range <= 0) return 0;
        // Task 4: subtract the blocking of the blocks crossed by the ray, then recompute the range for the
        // remaining strength.
        return strength(level) * GasTuning.ACTIVE.proximity.at(distance, range);
    }

    /** @return {@code true} on the tick where this carrier emits (one tick out of {@link #EMISSION_INTERVAL}) */
    public static boolean shouldEmit(LivingEntity carrier) {
        return Math.floorMod(carrier.level().getGameTime() + carrier.getId(), EMISSION_INTERVAL) == 0;
    }

    /**
     * Sends the carrier's contagion to every living entity in range. Called by {@code RadiationCapability.tickRadiation}
     * on the emission tick, server side, for carriers with a dose.
     */
    public static void emit(LivingEntity carrier, double dose) {
        int level = level(dose);
        if (level <= 0) return;
        double range = range(level);
        if (range <= 0 || strength(level) <= 0) return;

        AABB box = carrier.getBoundingBox().inflate(range);
        for (LivingEntity target : carrier.level().getEntitiesOfClass(LivingEntity.class, box,
                target -> target != carrier && target.isAlive())) {
            double rate = rateAt(level, carrier.position().distanceTo(target.position()));
            if (rate > 0) RadiationCapability.applyEntityContagion(target, rate, carrier);
        }
    }
}
