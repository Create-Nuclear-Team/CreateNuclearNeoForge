package net.nuclearteam.createnuclear.content.radiation.gas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;

/**
 * Exposure of an entity to the radioactive gas: concentration -> exposure 0..100% -> dose.
 * <p>
 * The concentration is read from the map of {@link RadiationGasManager} (no gas block placed),
 * taking the highest value between the entity's feet and eyes.
 * <p>
 * Server side only: the manager does not exist on the client. The Geiger counter reads the exposure
 * computed by {@code GeigerExposure} and synced with the player, not this class.
 * <p>
 * Wired to the Irradiated effect by {@code RadiationCapability.getGasDose}: the dose is added to
 * {@code totalRaw}, then reduced by the entity's resistance (players, and mobs unless {@code gas_affects_mobs} is off).
 */
public final class RadiationGasExposure {
    /**
     * Concentration from which the exposure is 100%.
     * Independent from the display cap ({@link RadiationGasBlock#MAX_CONCENTRATION}):
     * a balancing value, to be tuned in task 3.
     */
    private static final double SATURATION = 15.0;

    /**
     * Dose at 100% exposure.
     * With the default thresholds, 60 is above {@code radiation_level_3} (50): full exposure gives Radiation IV
     * (before resistance). Single source in MAX mode: about 37 at 1 block (Radiation III), see task 3.
     */
    private static final double MAX_DOSE = 60.0;

    private RadiationGasExposure() {}

    /**
     * Exposure of the entity to the gas. Takes the highest value between feet and eyes:
     * an entity with only its head in the gas is exposed.
     *
     * @return 0..100
     */
    public static double getExposurePercent(ServerLevel level, LivingEntity entity) {
        RadiationGasManager manager = RadiationGasManager.get(level);
        double c = Math.max(manager.getConcentration(entity.blockPosition()), manager.getConcentration(BlockPos.containing(entity.getEyePosition())));
        return exposurePercent(c);
    }

    /**
     * Gas dose received by the entity.
     *
     * @return 0..{@link #MAX_DOSE}
     */
    public static double getDose(ServerLevel level, LivingEntity entity) {
        return toDose(getExposurePercent(level, entity));
    }

    /**
     * Concentration -> exposure, exponential curve {@code (e^(curve·x) - 1) / (e^curve - 1)}
     * ({@link GasTuning#curve}): 0 for x = 0, 1 for x = 1, and the end of the curve (close to
     * the source) rises very fast. Above {@link #SATURATION}, the exposure stays at 100%
     * (useful in sum mode, which has no cap).
     * <p>
     * Pure computation (no level, no entity): also used by the debug command.
     * Examples with {@link GasTuning#DEFAULT}: 13.3 -> ~63%; 7.9 -> ~13.5%; 3.5 -> ~2.9%; 15 and above -> 100%.
     *
     * @param concentration decimal concentration, no cap
     * @return 0..100
     */
    public static double exposurePercent(double concentration) {
        if (concentration <= 0) return 0;
        double curve = GasTuning.ACTIVE.curve;
        double x = Math.min(concentration / SATURATION, 1.0); // 0..1, capped at saturation
        return 100.0 * (Math.exp(curve * x) - 1) / (Math.exp(curve) - 1);
    }

    /**
     * Exposure -> dose, proportional.
     *
     * @param exposurePercent 0..100
     * @return 0..{@link #MAX_DOSE}
     */
    public static double toDose(double exposurePercent) {
        return exposurePercent / 100.0 * MAX_DOSE;
    }

    /**
     * Dose -> exposure, inverse of {@link #toDose}: puts any dose (biome, items) on the gas exposure scale,
     * 100% being {@link #MAX_DOSE}. Not capped: a dose above {@link #MAX_DOSE} gives more than 100%.
     * Used by the Geiger counter.
     *
     * @param dose dose before resistance
     * @return exposure in percent, 0 or more
     */
    public static double toExposurePercent(double dose) {
        return Math.max(0, dose) / MAX_DOSE * 100.0;
    }
}
