package net.nuclearteam.createnuclear.content.radiation;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.nuclearteam.createnuclear.api.radiation.RadiationRegistry;
import net.nuclearteam.createnuclear.infrastructure.config.CNConfigs;
import net.nuclearteam.createnuclear.infrastructure.worldgen.biome.PersistentIrradiatedZones;

import javax.annotation.Nullable;

/**
 * Radiation rate of the place: explosion zone, or irradiated biome. Shared by the accumulated dose
 * ({@code RadiationCapability}) and the Geiger counter, which must read the same value.
 */
public class BiomeRadiation {
    private BiomeRadiation() {}

    /**
     * Inside an explosion zone, the zone replaces the value of the biome: never both. The biome value remains for
     * an irradiated biome without a zone (explosion older than the zones, {@code /fillbiome}).
     *
     * @param biome biome at this position, {@code null} if unknown
     * @return rate, {@code biome_rate_factor} applied to the biome value but not to the zones
     */
    public static double getRate(ServerLevel level, BlockPos pos, @Nullable ResourceKey<Biome> biome) {
        double zoneRate = PersistentIrradiatedZones.get(level).getRate(pos);
        if (zoneRate > 0) return zoneRate;
        if (biome == null) return 0;
        return RadiationRegistry.getRadiation(biome, null) * CNConfigs.server().radiation.biomeRateFactor.get();
    }
}
