package net.nuclearteam.createnuclear.content.radiation.gas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.nuclearteam.createnuclear.content.radiation.RadiationProximity;

/**
 * Exposure of an entity to the radioactive gas: concentration = rate -> exposure 0..100 %.
 * <p>
 * The concentration is read from the map of {@link RadiationGasManager} (no gas block placed),
 * taking the highest value between the entity's feet and eyes. Since the sigmoid curve
 * ({@link RadiationProximity}), the concentration is directly the gas <b>rate</b>: {@code strength × proximity}.
 * The rate feeds the accumulated dose like every other source ({@code RadiationCapability.tickRadiation}).
 * <p>
 * Server side only: the manager does not exist on the client. The Geiger counter reads the exposure
 * computed by {@code GeigerExposure} and synced with the player, not this class.
 */
public final class RadiationGasExposure {
    /**
     * Rate counted as 100 % exposure (Geiger, debug): the rate at the foot of a strength 15 source, the strongest
     * debug source ({@link RadiationGasBlock#MAX_CONCENTRATION}). Stronger sources (reactor leak) or several
     * sources in {@code sum} mode can go beyond it: the exposure is then capped at 100 %.
     */
    public static final double REFERENCE_MAX_RATE = RadiationGasBlock.MAX_CONCENTRATION;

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
}
