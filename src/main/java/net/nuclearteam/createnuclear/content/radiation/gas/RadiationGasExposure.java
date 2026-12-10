package net.nuclearteam.createnuclear.content.radiation.gas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.nuclearteam.createnuclear.content.radiation.RadiationProximity;

/**
 * Exposure of an entity to the radioactive gas: concentration = rate -> exposure 0..100 % (and dose, temporary).
 * <p>
 * The concentration is read from the map of {@link RadiationGasManager} (no gas block placed),
 * taking the highest value between the entity's feet and eyes. Since the sigmoid curve
 * ({@link RadiationProximity}), the concentration is directly the gas <b>rate</b>: {@code strength × proximity}.
 * <p>
 * <b>Temporary (task 2, part 1):</b> the Irradiated effect still follows the instantaneous dose, so the rate is
 * converted into a dose with {@link #TEMP_DOSE_PER_RATE}. Part 2 (accumulation) removes this conversion:
 * the rate then feeds the accumulated dose directly.
 * <p>
 * Server side only: the manager does not exist on the client. The Geiger counter reads the exposure
 * computed by {@code GeigerExposure} and synced with the player, not this class.
 * <p>
 * Wired to the Irradiated effect by {@code RadiationCapability.getGasDose}: the dose is added to
 * {@code totalRaw}, then reduced by the entity's resistance (players, and mobs unless {@code gas_affects_mobs} is off).
 */
public final class RadiationGasExposure {
    /**
     * Rate counted as 100 % exposure (Geiger, debug): the rate at the foot of a strength 15 source, the strongest
     * debug source ({@link RadiationGasBlock#MAX_CONCENTRATION}). Stronger sources (reactor leak) or several
     * sources in {@code sum} mode can go beyond it: the exposure is then capped at 100 %.
     */
    public static final double REFERENCE_MAX_RATE = RadiationGasBlock.MAX_CONCENTRATION;

    /**
     * <b>Temporary</b>, removed with the accumulation (task 2, part 2): instantaneous dose per point of rate.
     * Chosen so that the strongest point stays where the old curve put it: strength 15 at 1 block gives a rate of
     * ~14.8, so a dose of ~37 (Radiation III with the default thresholds, as before the sigmoid).
     */
    public static final double TEMP_DOSE_PER_RATE = 2.5;

    private RadiationGasExposure() {}

    /**
     * Gas rate received by the entity. Takes the highest value between feet and eyes:
     * an entity with only its head in the gas is exposed.
     *
     * @return 0 or more, no cap ({@code sum} mode)
     */
    public static double getRate(ServerLevel level, LivingEntity entity) {
        RadiationGasManager manager = RadiationGasManager.get(level);
        return Math.max(manager.getConcentration(entity.blockPosition()), manager.getConcentration(BlockPos.containing(entity.getEyePosition())));
    }

    /**
     * Gas dose received by the entity (<b>temporary</b>, see {@link #TEMP_DOSE_PER_RATE}).
     */
    public static double getDose(ServerLevel level, LivingEntity entity) {
        return toDose(getRate(level, entity));
    }

    /**
     * Rate -> exposure: {@code rate / REFERENCE_MAX_RATE}, capped at 100 %.
     * Pure computation (no level, no entity): also used by the debug command.
     *
     * @param rate gas rate (concentration), no cap
     * @return 0..100
     */
    public static double exposurePercent(double rate) {
        if (rate <= 0) return 0;
        return Math.min(100.0, rate / REFERENCE_MAX_RATE * 100.0);
    }

    /**
     * Rate -> instantaneous dose (<b>temporary</b>, see {@link #TEMP_DOSE_PER_RATE}).
     *
     * @param rate gas rate (concentration)
     * @return dose before resistance
     */
    public static double toDose(double rate) {
        return Math.max(0, rate) * TEMP_DOSE_PER_RATE;
    }

    /**
     * Dose -> exposure, inverse of {@link #toDose} then {@link #exposurePercent}: puts any instantaneous dose
     * (biome, items) on the gas exposure scale. Not capped. Used by the Geiger counter
     * (<b>temporary</b>: with the accumulation, biome and items become rates too, and the Geiger reads the rate).
     *
     * @param dose dose before resistance
     * @return exposure in percent, 0 or more
     */
    public static double toExposurePercent(double dose) {
        return Math.max(0, dose) / toDose(REFERENCE_MAX_RATE) * 100.0;
    }
}
