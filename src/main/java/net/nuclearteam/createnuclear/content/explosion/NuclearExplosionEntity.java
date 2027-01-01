package net.nuclearteam.createnuclear.content.explosion;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.nuclearteam.createnuclear.*;
import net.nuclearteam.createnuclear.content.enriching.fire.EnrichingFireBlock;
import net.nuclearteam.createnuclear.foundation.utility.Maths;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.Stack;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class NuclearExplosionEntity extends Entity {
    private static final Set<UUID> MUSHROOM_CLOUD_SPAWNED = ConcurrentHashMap.newKeySet();
    private static final int BLAST_WAVE_TICKS = 40;
    private static final int MAX_CHUNKS_PER_TICK = 3;
    private static final int MAX_BLOCKS_CARVED_PER_TICK = 4096;
    // Conservative upper bound for widthSimplexNoise1 = (noise - 0.5F) * 0.45F + 0.55F (noise in [-1, 1] => max 0.775F).
    private static final float MAX_WIDTH_NOISE_FACTOR = 1.0F;
    private static final int INTERIOR_CLEAR_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private boolean spawnedParticle = false;
    private boolean queuedChunks = false;
    private Stack<BlockPos> destroyingChunks = new Stack<>();
    private static final EntityDataAccessor<Float> SIZE = SynchedEntityData.defineId(NuclearExplosionEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> NO_GRIEFING = SynchedEntityData.defineId(NuclearExplosionEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> INTENTIONAL_GAME_DESIGN = SynchedEntityData.defineId(NuclearExplosionEntity.class, EntityDataSerializers.BOOLEAN);
    private boolean loadingChunks = false;
    private int forcedCenterChunkX = 0;
    private int forcedCenterChunkZ = 0;
    private int forcedChunkRadius = -1;
    @Nullable
    private Explosion dummyExplosion;

    public NuclearExplosionEntity(EntityType<?> entityType, Level level) {
        super(entityType, level);
    }

    public void tick() {
        super.tick();
        int chunksAffected = getChunksAffected();
        int radius = chunksAffected * 15;
        if (!spawnedParticle) {
            spawnedParticle = true;
            if (level().isClientSide && MUSHROOM_CLOUD_SPAWNED.add(this.getUUID())) {
                int particleY = (int) Math.ceil(this.getY());
                while (particleY > level().getMinBuildHeight() && particleY > this.getY() - radius / 2F && isDestroyable(level().getBlockState(BlockPos.containing(this.getX(), particleY, this.getZ())))) {
                    particleY--;
                }

                level().addAlwaysVisibleParticle(CNParticleRegistry.NUCLEAR_MUSHROOM_CLOUD.get(), true, this.getX(), particleY + 2, this.getZ(), this.getSize(), isIntentionalGameDesign() ? 1.0F : 0.0F, 0);
            }
        }
        boolean carvingDone = level().isClientSide || isNoGriefing() || (queuedChunks && destroyingChunks.isEmpty());
        if (tickCount > BLAST_WAVE_TICKS && carvingDone) {
            this.remove(RemovalReason.DISCARDED);
            return;
        }

        if (!level().isClientSide && !isNoGriefing()) {
            if (!loadingChunks && !this.isRemoved()) {
                loadChunksAround(true);
            }
            if (!queuedChunks) {
                queuedChunks = true;
                queueChunksToDestroy(chunksAffected, radius);
            } else if (!destroyingChunks.isEmpty()) {
                int chunksProcessed = 0;
                int blocksCarved = 0;
                while (!destroyingChunks.isEmpty() && chunksProcessed < MAX_CHUNKS_PER_TICK && blocksCarved < MAX_BLOCKS_CARVED_PER_TICK) {
                    blocksCarved += removeChunk(radius);
                    chunksProcessed++;
                }
            }
        }

        if (tickCount <= BLAST_WAVE_TICKS) {
            AABB killBox = this.getBoundingBox().inflate(radius + radius * 0.5F, radius * 0.6, radius + radius * 0.5F);
            float flingStrength = getSize() * 0.33F;
            float maximumDistance = radius + radius * 0.5F + 1;

            for (LivingEntity entity : this.level().getEntitiesOfClass(LivingEntity.class, killBox)) {
                float dist = entity.distanceTo(this);
                float damage = calculateDamage(dist, maximumDistance);
                if (damage <= 0) {
                    continue;
                }

                Vec3 vec3 = entity.position().subtract(this.position()).add(0, 0.3, 0).normalize();
                float playerFling = entity instanceof Player ? 0.5F * flingStrength : flingStrength;

                if (entity.getType().is(CNTags.CNEntityTags.IRRADIATED_IMMUNE.tag)) {
                    damage *= 0.25F;
                    playerFling *= 0.1F;
                }

                if (damage > 0) {
                    entity.hurt(CNDamageTypes.radiation(entity.level()), damage);
                    entity.setDeltaMovement(vec3.scale(damage * 0.1F * playerFling));
                }
            }
        }
    }

    private void queueChunksToDestroy(int chunksAffected, int radius) {
        BlockPos center = this.blockPosition();
        int minBuildY = level().getMinBuildHeight();
        int maxBuildY = level().getMaxBuildHeight() - 1;
        int maxVerticalDelta = (int) Math.ceil(0.6F * radius);
        int minTargetY = Math.max(minBuildY, center.getY() - maxVerticalDelta);
        int maxTargetY = Math.min(maxBuildY, center.getY() + maxVerticalDelta);
        int minJ = Math.max(-chunksAffected, Math.floorDiv(minTargetY - center.getY() - 15, 16));
        int maxJ = Math.min(chunksAffected, Math.floorDiv(maxTargetY - center.getY(), 16));

        for (int i = -chunksAffected; i <= chunksAffected; i++) {
            int sx = center.getX() + i * 16;
            for (int j = minJ; j <= maxJ; j++) {
                int sy = center.getY() + j * 16;
                for (int k = -chunksAffected; k <= chunksAffected; k++) {
                    int sz = center.getZ() + k * 16;
                    if (sectionIntersectsCrater(center, sx, sy, sz, radius, minBuildY, maxBuildY)) {
                        destroyingChunks.push(new BlockPos(sx, sy, sz));
                    }
                }
            }
        }
        destroyingChunks.sort((blockPos1, blockPos2) -> Double.compare(blockPos2.distManhattan(center), blockPos1.distManhattan(center)));
    }

    private static boolean sectionIntersectsCrater(BlockPos center, int sx, int sy, int sz, int radius, int minBuildY, int maxBuildY) {
        int clampedMinY = Math.max(sy, minBuildY);
        int clampedMaxY = Math.min(sy + 15, maxBuildY);
        if (clampedMinY > clampedMaxY) {
            return false;
        }
        int closestY = Mth.clamp(center.getY(), clampedMinY, clampedMaxY);
        float maxYDist = Maths.smin(0.6F - Math.abs(center.getY() - closestY) / (float) radius, 0.6F, 0.2F);
        if (maxYDist <= 0.0F) {
            return false;
        }
        int closestX = Mth.clamp(center.getX(), sx, sx + 15);
        int closestZ = Mth.clamp(center.getZ(), sz, sz + 15);
        double dx = closestX - center.getX();
        double dz = closestZ - center.getZ();
        double minHorizDistSq = dx * dx + dz * dz + 1.0;
        double maxTargetRadius = maxYDist * (1.0 + MAX_WIDTH_NOISE_FACTOR) * radius * radius;
        return minHorizDistSq <= maxTargetRadius;
    }

    @Override
    public void remove(Entity.RemovalReason removalReason) {
        if (!level().isClientSide && (loadingChunks || forcedChunkRadius >= 0)) {
            loadChunksAround(false);
        }
        if (level().isClientSide && removalReason.shouldDestroy()) {
            MUSHROOM_CLOUD_SPAWNED.remove(this.getUUID());
        }
        super.remove(removalReason);
    }


    private int getChunksAffected() {
        return (int) Math.ceil(this.getSize());
    }

    private void loadChunksAround(boolean load) {
        if (this.level() instanceof ServerLevel serverLevel) {
            if (load) {
                if (forcedChunkRadius >= 0) {
                    return;
                }
                ChunkPos chunkPos = new ChunkPos(this.blockPosition());
                int dist = getChunksAffected();
                forcedCenterChunkX = chunkPos.x;
                forcedCenterChunkZ = chunkPos.z;
                forcedChunkRadius = dist;
                loadingChunks = true;
                for (int i = -dist; i <= dist; i++) {
                    for (int j = -dist; j <= dist; j++) {
                        serverLevel.setChunkForced(forcedCenterChunkX + i, forcedCenterChunkZ + j, true);
                    }
                }
            } else {
                int centerX;
                int centerZ;
                int dist;
                if (forcedChunkRadius >= 0) {
                    centerX = forcedCenterChunkX;
                    centerZ = forcedCenterChunkZ;
                    dist = forcedChunkRadius;
                } else if (loadingChunks) {
                    ChunkPos chunkPos = new ChunkPos(this.blockPosition());
                    centerX = chunkPos.x;
                    centerZ = chunkPos.z;
                    dist = Math.max(getChunksAffected(), serverLevel.getServer().getPlayerList().getViewDistance() / 2);
                } else {
                    return;
                }
                loadingChunks = false;
                forcedChunkRadius = -1;
                for (int i = -dist; i <= dist; i++) {
                    for (int j = -dist; j <= dist; j++) {
                        serverLevel.setChunkForced(centerX + i, centerZ + j, false);
                    }
                }
            }
        }
    }

    private float calculateDamage(float dist, float max) {
        float revert = (max - dist) / max;
        float baseDmg = this.getSize() <= 1.5F ? 100 : 100 + (this.getSize() - 1.5F) * 400;
        return revert * baseDmg;
    }

    private int removeChunk(int radius) {
        BlockPos chunkCorner = destroyingChunks.pop();
        BlockPos center = this.blockPosition();
        int centerX = center.getX();
        int centerY = center.getY();
        int centerZ = center.getZ();
        int minBuildY = level().getMinBuildHeight();
        int maxBuildY = level().getMaxBuildHeight() - 1;

        BlockPos.MutableBlockPos carve = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos carveBelow = new BlockPos.MutableBlockPos();

        if (dummyExplosion == null) {
            dummyExplosion = new Explosion(level(), this, this.getX(), this.getY(), this.getZ(), 10.0F, false, Explosion.BlockInteraction.DESTROY);
        }

        double maxYDistGlobal = Maths.smin(0.6F, 0.6F, 0.2F);
        double maxHorizontalRadiusSq = maxYDistGlobal * (1.0 + MAX_WIDTH_NOISE_FACTOR) * radius * radius;
        double rimMargin = 4.0 * radius + 4.0;
        float interiorMaxDy = 0.6F * radius - 2.0F;
        int carvedCount = 0;

        for (int x = 0; x < 16; x++) {
            int bx = chunkCorner.getX() + x;
            double dx = bx - centerX;
            double dxSq = dx * dx;
            for (int z = 0; z < 16; z++) {
                int bz = chunkCorner.getZ() + z;
                double dz = bz - centerZ;
                double distToCenter = dxSq + 1.0 + dz * dz;
                if (distToCenter > maxHorizontalRadiusSq) {
                    continue;
                }

                for (int y = 15; y >= 0; y--) {
                    int by = chunkCorner.getY() + y;
                    if (by < minBuildY || by > maxBuildY) {
                        continue;
                    }

                    int absDy = Math.abs(centerY - by);
                    float yDist = Maths.smin(0.6F - absDy / (float) radius, 0.6F, 0.2F);
                    if (yDist <= 0.0F || distToCenter > yDist * (1.0 + MAX_WIDTH_NOISE_FACTOR) * radius * radius) {
                        continue;
                    }

                    float widthSimplexNoise1 = (Maths.sampleNoise3D((float) bx, (float) by, (float) bz, (float) radius) - 0.5F) * 0.45F + 0.55F;
                    double targetRadius = yDist * (radius + widthSimplexNoise1 * radius) * radius;
                    if (distToCenter > targetRadius) {
                        continue;
                    }

                    carve.set(bx, by, bz);
                    BlockState state = level().getBlockState(carve);
                    if ((state.isAir() && state.getFluidState().isEmpty()) || !isDestroyable(state)) {
                        continue;
                    }

                    BlockPos immutablePos = carve.immutable();
                    boolean isInterior = (distToCenter + rimMargin < targetRadius) && (by > minBuildY + 1) && (absDy < interiorMaxDy);

                    if (isInterior) {
                        level().setBlock(immutablePos, Blocks.AIR.defaultBlockState(), INTERIOR_CLEAR_FLAGS);
                        state.getBlock().wasExploded(level(), immutablePos, dummyExplosion);
                    } else {
                        state.onBlockExploded(level(), immutablePos, dummyExplosion);
                        if (level().getBlockState(immutablePos).is(state.getBlock())) {
                            level().setBlock(immutablePos, Blocks.AIR.defaultBlockState(), INTERIOR_CLEAR_FLAGS);
                        }
                    }
                    carvedCount++;

                    if (!isInterior && by > minBuildY && random.nextFloat() < 0.15F) {
                        carveBelow.set(bx, by - 1, bz);
                        BlockState belowState = level().getBlockState(carveBelow);
                        if (!belowState.isAir() && EnrichingFireBlock.canSurviveOnBlock(belowState)) {
                            level().setBlockAndUpdate(immutablePos, CNBlocks.ENRICHING_FIRE.get().defaultBlockState());
                        }
                    }
                }
            }
        }
        return carvedCount;
    }

    private boolean isDestroyable(BlockState state) {
        return !(state.getBlock().getExplosionResistance() >= 3600000);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(SIZE, 1.0F);
        builder.define(NO_GRIEFING, false);
        builder.define(INTENTIONAL_GAME_DESIGN, false);
    }

    public float getSize() {
        return this.entityData.get(SIZE);
    }

    public void setSize(float f) {
        this.entityData.set(SIZE, f);
    }

    public boolean isNoGriefing() {
        return this.entityData.get(NO_GRIEFING);
    }

    public void setNoGriefing(boolean noGriefing) {
        this.entityData.set(NO_GRIEFING, noGriefing);
    }

    public boolean isIntentionalGameDesign() {
        return this.entityData.get(INTENTIONAL_GAME_DESIGN);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag compoundTag) {
        loadingChunks = compoundTag.getBoolean("WasLoadingChunks");
        if (compoundTag.contains("Size")) {
            setSize(compoundTag.getFloat("Size"));
        }
        if (compoundTag.contains("NoGriefing")) {
            setNoGriefing(compoundTag.getBoolean("NoGriefing"));
        }
        if (compoundTag.contains("IntentionalGameDesign")) {
            this.entityData.set(INTENTIONAL_GAME_DESIGN, compoundTag.getBoolean("IntentionalGameDesign"));
        }
        if (compoundTag.contains("ExplosionTickCount")) {
            this.tickCount = compoundTag.getInt("ExplosionTickCount");
        }
        if (compoundTag.contains("FinishedCarving")) {
            this.queuedChunks = compoundTag.getBoolean("FinishedCarving");
        }
        if (compoundTag.contains("ForcedChunkRadius")) {
            this.forcedCenterChunkX = compoundTag.getInt("ForcedCenterChunkX");
            this.forcedCenterChunkZ = compoundTag.getInt("ForcedCenterChunkZ");
            this.forcedChunkRadius = compoundTag.getInt("ForcedChunkRadius");
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag compoundTag) {
        compoundTag.putBoolean("WasLoadingChunks", loadingChunks);
        compoundTag.putFloat("Size", getSize());
        compoundTag.putBoolean("NoGriefing", isNoGriefing());
        compoundTag.putBoolean("IntentionalGameDesign", isIntentionalGameDesign());
        compoundTag.putInt("ExplosionTickCount", this.tickCount);
        compoundTag.putBoolean("FinishedCarving", queuedChunks && destroyingChunks.isEmpty());
        if (forcedChunkRadius >= 0) {
            compoundTag.putInt("ForcedCenterChunkX", forcedCenterChunkX);
            compoundTag.putInt("ForcedCenterChunkZ", forcedCenterChunkZ);
            compoundTag.putInt("ForcedChunkRadius", forcedChunkRadius);
        }
    }
}
