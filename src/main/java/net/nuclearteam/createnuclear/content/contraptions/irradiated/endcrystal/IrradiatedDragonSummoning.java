package net.nuclearteam.createnuclear.content.contraptions.irradiated.endcrystal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.end.EndDragonFight;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.EndPodiumFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.SpikeFeature;
import net.minecraft.world.level.levelgen.feature.configurations.SpikeConfiguration;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.nuclearteam.createnuclear.CNEntityType;
import net.nuclearteam.createnuclear.content.contraptions.irradiated.dragon.IrradiatedDragon;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Summoning of the irradiated dragon with 4 {@link IrradiatedEndCrystal}s placed on the exit portal,
 * mirroring vanilla {@code EndDragonFight#tryRespawn} without touching the vanilla fight.
 * <p>
 * Vanilla looks for an {@code EndCrystal} intersecting the 1x1x1 box at
 * {@code portalLocation.above().relative(direction, 2)} for each horizontal direction. A crystal sitting on
 * the bedrock rim (3 blocks from the center) intersects that box thanks to its 2-block-wide hitbox. We use
 * the exact same boxes, but filtered on {@link IrradiatedEndCrystal}, which does not extend
 * {@code EndCrystal}: vanilla never sees our crystals and we never see vanilla ones.
 * <p>
 * {@code EndDragonFight#portalLocation} is private, so the center is derived from the placed crystal
 * instead: it is one of the 4 positions 3 blocks away from it, on the same Y, and must be the bedrock
 * pillar located at {@link EndPodiumFeature#getLocation}.
 * <p>
 * Like the vanilla respawn, the sequence rebuilds the obsidian towers one by one and puts a tower
 * {@link IrradiatedEndCrystal} on each of them (these heal the dragon). The exit portal is closed when the
 * dragon appears and reopened when it dies (see {@link #onDragonRemoved}).
 */
public final class IrradiatedDragonSummoning {

    /** Horizontal distance between the portal center and a crystal slot box, as in vanilla. */
    private static final int SLOT_DISTANCE = 2;
    /** Horizontal distance between the portal center and the rim block a crystal is placed on. */
    private static final int RIM_DISTANCE = 3;
    /** Radius around the portal in which vanilla crystals with a beam mean a vanilla respawn is running. */
    private static final double VANILLA_SEQUENCE_RADIUS = 64;
    /** Height above the portal center at which the dragon appears (portal at ~Y 65, so ~Y 115, above the obsidian pillars). */
    private static final int SPAWN_HEIGHT = 50;
    /** Distances from the portal center tried for the landing spot, in order. */
    private static final int[] LANDING_RADII = {18, 14, 10};
    private static final int LANDING_ANGLES = 8;
    private static final int MAX_LANDING_HEIGHT_DIFF = 6;

    /** Sequence tick at which the first tower is rebuilt (vanilla waits 100 ticks too). */
    static final int TOWERS_START_TICK = 100;
    /** Ticks spent on each tower: the beams aim at it, then it is rebuilt on the last tick (as in vanilla). */
    static final int TICKS_PER_TOWER = 40;
    /** Ticks between the last tower and the crystals shattering, beams aimed at the summon point. */
    static final int DRAGON_CHARGE_TICKS = 60;
    /** Half size of the box cleared around a tower top before rebuilding it (vanilla value). */
    private static final int TOWER_CLEAR_RADIUS = 10;

    private IrradiatedDragonSummoning() {}

    /**
     * Called after an irradiated crystal has been placed (server side). Starts the sequence if the 4
     * slots of the exit portal are filled and nothing is already happening.
     */
    public static void tryStart(ServerLevel level, BlockPos crystalPos) {
        if (level.dimension() != Level.END)
            return;
        EndDragonFight fight = level.getDragonFight();
        if (fight == null || !fight.hasPreviouslyKilledDragon())
            return;

        BlockPos center = findPortalCenter(level, crystalPos);
        if (center == null)
            return;

        List<IrradiatedEndCrystal> crystals = new ArrayList<>();
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            List<IrradiatedEndCrystal> found = level.getEntitiesOfClass(IrradiatedEndCrystal.class,
                new AABB(center.relative(direction, SLOT_DISTANCE)), c -> c.isAlive() && !c.isBusy());
            if (found.isEmpty())
                return;
            crystals.add(found.get(0));
        }

        if (isFightInProgress(level, center))
            return;

        for (int i = 0; i < crystals.size(); i++)
            crystals.get(i).startSummoning(center, i == 0);
    }

    /**
     * @return the portal center at crystal height (the block vanilla calls {@code portalLocation.above()}),
     * or {@code null} if the crystal is not on the exit portal rim.
     */
    @Nullable
    private static BlockPos findPortalCenter(ServerLevel level, BlockPos crystalPos) {
        BlockPos podium = EndPodiumFeature.getLocation(BlockPos.ZERO);
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos candidate = crystalPos.relative(direction, RIM_DISTANCE);
            if (candidate.getX() != podium.getX() || candidate.getZ() != podium.getZ())
                continue;
            // The center of the exit portal is the bedrock pillar.
            if (level.getBlockState(candidate).is(Blocks.BEDROCK) && level.getBlockState(candidate.below()).is(Blocks.BEDROCK))
                return candidate;
        }
        return null;
    }

    /**
     * Neither a dragon alive, nor a vanilla respawn running (vanilla crystals beaming), nor an irradiated
     * dragon alive.
     */
    private static boolean isFightInProgress(ServerLevel level, BlockPos center) {
        return isVanillaFightInProgress(level, center) || isIrradiatedDragonAlive(level);
    }

    /** A vanilla dragon alive, or a vanilla respawn running (vanilla crystals beaming). */
    private static boolean isVanillaFightInProgress(ServerLevel level, BlockPos center) {
        if (!level.getDragons().isEmpty())
            return true;
        return !level.getEntitiesOfClass(EndCrystal.class,
            new AABB(center).inflate(VANILLA_SEQUENCE_RADIUS, level.getHeight(), VANILLA_SEQUENCE_RADIUS),
            c -> c.getBeamTarget() != null).isEmpty();
    }

    // ---------------------------------------------------------------------------------------------
    // Towers
    // ---------------------------------------------------------------------------------------------

    static List<SpikeFeature.EndSpike> getTowers(ServerLevel level) {
        return SpikeFeature.getSpikesForLevel(level);
    }

    /** Block the beams aim at while a tower is being rebuilt (where its crystal will float). */
    static BlockPos getTowerTop(SpikeFeature.EndSpike tower) {
        return new BlockPos(tower.getCenterX(), tower.getHeight() + 1, tower.getCenterZ());
    }

    /**
     * Rebuilds a tower like {@code DragonRespawnAnimation.SUMMONING_PILLARS}, then replaces the vanilla
     * crystal {@link SpikeFeature} puts on top by a tower {@link IrradiatedEndCrystal}.
     */
    static void rebuildTower(ServerLevel level, SpikeFeature.EndSpike tower) {
        int x = tower.getCenterX();
        int z = tower.getCenterZ();
        int height = tower.getHeight();

        // Crystals left over from a previous fight: explosions cannot destroy irradiated crystals.
        for (IrradiatedEndCrystal old : level.getEntitiesOfClass(IrradiatedEndCrystal.class, tower.getTopBoundingBox()))
            old.discard();

        for (BlockPos pos : BlockPos.betweenClosed(
            x - TOWER_CLEAR_RADIUS, height - TOWER_CLEAR_RADIUS, z - TOWER_CLEAR_RADIUS,
            x + TOWER_CLEAR_RADIUS, height + TOWER_CLEAR_RADIUS, z + TOWER_CLEAR_RADIUS))
            level.removeBlock(pos, false);
        level.explode(null, x + 0.5, height, z + 0.5, 5.0f, Level.ExplosionInteraction.BLOCK);

        SpikeConfiguration config = new SpikeConfiguration(false, List.of(tower), null);
        Feature.END_SPIKE.place(config, level, level.getChunkSource().getGenerator(), RandomSource.create(),
            new BlockPos(x, 45, z));

        for (EndCrystal vanilla : level.getEntitiesOfClass(EndCrystal.class, tower.getTopBoundingBox()))
            vanilla.discard();
        BlockPos top = getTowerTop(tower);
        IrradiatedEndCrystal crystal = new IrradiatedEndCrystal(level, top.getX() + 0.5, top.getY(), top.getZ() + 0.5);
        crystal.setTowerCrystal(true);
        level.addFreshEntity(crystal);
    }

    // ---------------------------------------------------------------------------------------------
    // Exit portal
    // ---------------------------------------------------------------------------------------------

    private static void setExitPortalActive(ServerLevel level, boolean active) {
        EndDragonFight fight = level.getDragonFight();
        if (fight != null)
            fight.spawnExitPortal(active);
    }

    /**
     * Called when an irradiated dragon is removed for good (killed, {@code /kill}, discarded; not when its
     * chunk unloads). Reopens the exit portal unless another fight still needs it closed.
     */
    public static void onDragonRemoved(ServerLevel level) {
        if (level.dimension() != Level.END)
            return;
        BlockPos center = EndPodiumFeature.getLocation(BlockPos.ZERO);
        if (isVanillaFightInProgress(level, center) || isIrradiatedDragonAlive(level))
            return;
        setExitPortalActive(level, true);
    }

    /** Called by the leader crystal once the 4 crystals have shattered. */
    static void onSequenceFinished(ServerLevel level, BlockPos center) {
        level.playSound(null, center, SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 5.0f, 0.6f);
        if (isIrradiatedDragonAlive(level))
            return;
        spawnIrradiatedDragon(level, center);
    }

    private static boolean isIrradiatedDragonAlive(ServerLevel level) {
        return !level.getEntities(CNEntityType.IRRADIATED_DRAGON.get(), LivingEntity::isAlive).isEmpty();
    }

    /**
     * Block where the crystal beams converge and where the dragon appears (its body is centered on it).
     *
     * @param center portal center at crystal height
     */
    static BlockPos getSummonPoint(BlockPos center) {
        return center.above(SPAWN_HEIGHT);
    }

    /**
     * Spawns the dragon flying above the portal, centered on the point the beams converge on; it then
     * glides to a landing spot on the island (see {@link IrradiatedDragon#startArrival}). The exit
     * portal closes until the dragon dies.
     */
    private static void spawnIrradiatedDragon(ServerLevel level, BlockPos center) {
        IrradiatedDragon dragon = CNEntityType.IRRADIATED_DRAGON.create(level);
        if (dragon == null)
            return;
        // The beams aim at the center of the summon block: put the middle of the hitbox there.
        Vec3 summonPoint = Vec3.atCenterOf(getSummonPoint(center));
        Vec3 spawn = summonPoint.subtract(0.0, dragon.getBbHeight() / 2.0, 0.0);
        Vec3 landing = findLandingSpot(level, center);
        float yaw = (float) (Mth.atan2(landing.z - spawn.z, landing.x - spawn.x) * Mth.RAD_TO_DEG) - 90.0f;
        dragon.moveTo(spawn.x, spawn.y, spawn.z, yaw, 0.0f);
        dragon.setYHeadRot(yaw);
        dragon.setYBodyRot(yaw);
        dragon.finalizeSpawn(level, level.getCurrentDifficultyAt(center), MobSpawnType.EVENT, null);
        dragon.startArrival(landing);
        if (!level.addFreshEntity(dragon))
            return;
        setExitPortalActive(level, false);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, summonPoint.x, summonPoint.y, summonPoint.z, 1, 0, 0, 0, 0);
    }

    /**
     * Picks a solid spot on the island around the portal, away from it so the dragon does not land in it.
     * Falls back to the portal rim if nothing better is found.
     */
    private static Vec3 findLandingSpot(ServerLevel level, BlockPos center) {
        double startAngle = level.random.nextDouble() * Math.PI * 2.0;
        for (int radius : LANDING_RADII) {
            for (int i = 0; i < LANDING_ANGLES; i++) {
                double angle = startAngle + i * Math.PI * 2.0 / LANDING_ANGLES;
                int x = center.getX() + Mth.floor(Math.cos(angle) * radius);
                int z = center.getZ() + Mth.floor(Math.sin(angle) * radius);
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                // Skip the void and spots far above/below the portal (pillars, island edge).
                if (y <= level.getMinBuildHeight() + 1 || Math.abs(y - center.getY()) > MAX_LANDING_HEIGHT_DIFF)
                    continue;
                return new Vec3(x + 0.5, y, z + 0.5);
            }
        }
        return Vec3.atBottomCenterOf(center.relative(Direction.NORTH, RIM_DISTANCE + 4));
    }
}
