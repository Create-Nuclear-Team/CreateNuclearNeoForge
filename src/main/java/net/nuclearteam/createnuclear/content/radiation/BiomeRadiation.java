package net.nuclearteam.createnuclear.content.radiation;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;
import net.nuclearteam.createnuclear.api.radiation.RadiationRegistry;
import net.nuclearteam.createnuclear.infrastructure.config.CNConfigs;
import net.nuclearteam.createnuclear.infrastructure.worldgen.biome.PersistentIrradiatedZones;

import javax.annotation.Nullable;

/**
 * Radiation rate of the place: explosion zone, or irradiated biome. Shared by the accumulated dose
 * ({@code RadiationCapability}), the Geiger counter and the debug command, which must read the same value.
 */
public class BiomeRadiation {
    private BiomeRadiation() {}

    /**
     * Inside an explosion zone, the zone replaces the value of the biome: never both. The zone rate is read behind
     * the walls around the entity ({@code explosion_zone_wall_depth}), from {@link #exposurePoint}. The biome value
     * remains for an irradiated biome without a zone (explosion older than the zones, {@code /fillbiome}); it is
     * never blocked, as it has no centre to draw a line to.
     * <p>
     * A zone fully blocked by the walls gives 0, and the biome value does not take over: behind a shelter, the rate
     * of the place is 0.
     *
     * @param biome biome at the entity's position, {@code null} if unknown
     * @return rate, {@code biome_rate_factor} applied to the biome value but not to the zones
     */
    public static double getRate(ServerLevel level, Entity entity, @Nullable ResourceKey<Biome> biome) {
        PersistentIrradiatedZones zones = PersistentIrradiatedZones.get(level);
        Vec3 from = exposurePoint(entity);
        // Inside a zone (even fully blocked), the biome value does not apply
        if (zones.isInZone(from)) return zones.getRate(level, from);
        if (biome == null) return 0;
        return RadiationRegistry.getRadiation(biome, null) * CNConfigs.server().radiation.biomeRateFactor.get();
    }

    /**
     * Where an entity receives the radiation of the place: the centre of its bounding box, like the entity sources
     * ({@link EntityRadiationSource#emit}). Its block does not count as a wall.
     */
    public static Vec3 exposurePoint(Entity entity) {
        return entity.getBoundingBox().getCenter();
    }
}
