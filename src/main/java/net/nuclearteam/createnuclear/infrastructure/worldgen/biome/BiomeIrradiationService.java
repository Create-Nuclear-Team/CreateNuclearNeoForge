package net.nuclearteam.createnuclear.infrastructure.worldgen.biome;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.nuclearteam.createnuclear.infrastructure.config.CNConfigs;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class BiomeIrradiationService {
    public static void circularArea(ServerLevel serverLevel, BlockPos center, ResourceKey<Biome> defaultTarget, int radius) {
        Registry<Biome> biomeRegistry = serverLevel.registryAccess().registryOrThrow(Registries.BIOME);

        Holder<Biome> currentAtCenter = serverLevel.getBiome(center);
        ResourceKey<Biome> targetAtCenter = BiomeIrradiationMappings.resolveTarget(currentAtCenter, defaultTarget);
        if (currentAtCenter.is(targetAtCenter)) {
            return;
        }

        int minX = center.getX() - radius;
        int maxX = center.getX() + radius;
        int minZ = center.getZ() - radius;
        int maxZ = center.getZ() + radius;

        double radiusSq = (double) radius * (double) radius;
        Map<ResourceKey<Biome>, Holder<Biome>> targetHolders = new HashMap<>();

        List<ChunkAccess> chunks = new ArrayList<>();
        int minChunkZ = SectionPos.blockToSectionCoord(minZ);
        int maxChunkZ = SectionPos.blockToSectionCoord(maxZ);
        int minChunkX = SectionPos.blockToSectionCoord(minX);
        int maxChunkX = SectionPos.blockToSectionCoord(maxX);

        for (int cz = minChunkZ; cz <= maxChunkZ; ++cz) {
            for (int cx = minChunkX; cx <= maxChunkX; ++cx) {
                if (!chunkIntersectsCircle(cx, cz, center.getX(), center.getZ(), radiusSq)) {
                    continue;
                }
                ChunkAccess chunkAccess = serverLevel.getChunk(cx, cz, ChunkStatus.FULL, false);
                if (chunkAccess != null) {
                    boolean[] modified = { false };
                    BiomeResolver resolver = createCircularResolver(biomeRegistry, targetHolders, center, radiusSq, defaultTarget, chunkAccess, modified);
                    chunkAccess.fillBiomesFromNoise(resolver, serverLevel.getChunkSource().randomState().sampler());
                    if (modified[0]) {
                        chunkAccess.setUnsaved(true);
                        chunks.add(chunkAccess);
                    }
                }
            }
        }

        if (chunks.isEmpty()) {
            return;
        }

        PersistentIrradiatedZones.get(serverLevel).addChunks(chunks.stream().map(ChunkAccess::getPos).toList());
        serverLevel.getChunkSource().chunkMap.resendBiomesForChunks(chunks);
    }

    private static boolean chunkIntersectsCircle(int chunkX, int chunkZ, int centerX, int centerZ, double radiusSq) {
        int minBlockX = SectionPos.sectionToBlockCoord(chunkX);
        int maxBlockX = minBlockX + 15;
        int minBlockZ = SectionPos.sectionToBlockCoord(chunkZ);
        int maxBlockZ = minBlockZ + 15;
        double closestX = Mth.clamp((double) centerX, minBlockX, maxBlockX);
        double closestZ = Mth.clamp((double) centerZ, minBlockZ, maxBlockZ);
        double dx = closestX - centerX;
        double dz = closestZ - centerZ;
        return (dx * dx) + (dz * dz) <= radiusSq;
    }

    public static boolean restoreArea(ServerLevel serverLevel, BlockPos pos) {
        ChunkPos centerChunk = new ChunkPos(pos);
        PersistentIrradiatedZones zones = PersistentIrradiatedZones.get(serverLevel);

        List<ChunkAccess> restored = new ArrayList<>();
        for (ChunkPos target : resolveRestoreTargets(centerChunk)) {
            if (!zones.containsChunk(target)) continue;

            ChunkAccess chunkAccess = serverLevel.getChunk(target.x, target.z, ChunkStatus.FULL, false);
            if (chunkAccess == null) continue;

            BiomeResolver resolver = (x, y, z, sample) -> serverLevel.getChunkSource().getGenerator().getBiomeSource().getNoiseBiome(x, y, z, sample);

            chunkAccess.fillBiomesFromNoise(resolver, serverLevel.getChunkSource().randomState().sampler());
            chunkAccess.setUnsaved(true);
            restored.add(chunkAccess);

            zones.removeChunk(target);
        }

        if (restored.isEmpty()) return false;

        serverLevel.getChunkSource().chunkMap.resendBiomesForChunks(restored);

        return true;
    }

    private static List<ChunkPos> resolveRestoreTargets(ChunkPos center) {
        if (!CNConfigs.server().biomeRestore.restoreInCircle.get()) {
            return List.of(center);
        }

        int radius = CNConfigs.server().biomeRestore.restoreRadiusChunks.get();
        List<ChunkPos> targets = new ArrayList<>();
        for (int dz = -radius; dz <= radius; dz++) {
            for (int dx = -radius; dx <= radius; dx++) {
                if (dx * dx + dz * dz <= radius * radius) {
                    targets.add(new ChunkPos(center.x + dx, center.z + dz));
                }
            }
        }

        return targets;
    }

    private static BiomeResolver createCircularResolver(
            Registry<Biome> biomeRegistry,
            Map<ResourceKey<Biome>, Holder<Biome>> targetHolders,
            BlockPos center,
            double radiusSq,
            ResourceKey<Biome> defaultTarget,
            ChunkAccess chunkAccess,
            boolean[] modified
    ) {
        int centerX = center.getX();
        int centerZ = center.getZ();
        return (x, y, z, noise) -> {
            Holder<Biome> current = chunkAccess.getNoiseBiome(x, y, z);

            int blockX = x << 2;
            int blockZ = z << 2;
            double distX = blockX - centerX;
            double distZ = blockZ - centerZ;

            if ((distX * distX) + (distZ * distZ) <= radiusSq) {
                ResourceKey<Biome> target = BiomeIrradiationMappings.resolveTarget(current, defaultTarget);
                if (!current.is(target)) {
                    modified[0] = true;
                    return targetHolders.computeIfAbsent(target, biomeRegistry::getHolderOrThrow);
                }
            }

            return current;
        };
    }
}
