package net.nuclearteam.createnuclear.content.contraptions.irradiated.endcrystal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.end.EndDragonFight;
import net.minecraft.world.level.levelgen.feature.EndPodiumFeature;
import net.minecraft.world.phys.AABB;
import net.nuclearteam.createnuclear.CreateNuclear;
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
 */
public final class IrradiatedDragonSummoning {

    /** Horizontal distance between the portal center and a crystal slot box, as in vanilla. */
    private static final int SLOT_DISTANCE = 2;
    /** Horizontal distance between the portal center and the rim block a crystal is placed on. */
    private static final int RIM_DISTANCE = 3;
    /** Radius around the portal in which vanilla crystals with a beam mean a vanilla respawn is running. */
    private static final double VANILLA_SEQUENCE_RADIUS = 64;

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
        if (!level.getDragons().isEmpty())
            return true;
        boolean vanillaRespawning = !level.getEntitiesOfClass(EndCrystal.class,
            new AABB(center).inflate(VANILLA_SEQUENCE_RADIUS, level.getHeight(), VANILLA_SEQUENCE_RADIUS),
            c -> c.getBeamTarget() != null).isEmpty();
        if (vanillaRespawning)
            return true;
        return isIrradiatedDragonAlive(level);
    }

    /** Called by the leader crystal once the 4 crystals have shattered. */
    static void onSequenceFinished(ServerLevel level, BlockPos center) {
        level.playSound(null, center, SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 5.0f, 0.6f);
        spawnIrradiatedDragon(level, center.above(4));
    }

    // =============================================================================================
    // TODO(irradiated-dragon): hook points for the irradiated dragon entity, which does not exist yet.
    // =============================================================================================

    /** TODO(irradiated-dragon): return true when an irradiated dragon is alive in this level. */
    private static boolean isIrradiatedDragonAlive(ServerLevel level) {
        return false;
    }

    /**
     * TODO(irradiated-dragon): spawn the irradiated dragon here, e.g.
     * <pre>{@code
     * IrradiatedDragon dragon = CNEntityType.IRRADIATED_DRAGON.create(level);
     * dragon.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, level.random.nextFloat() * 360f, 0f);
     * level.addFreshEntity(dragon);
     * }</pre>
     */
    private static void spawnIrradiatedDragon(ServerLevel level, BlockPos pos) {
        CreateNuclear.LOGGER.info("Irradiated dragon summoning finished at {} (dragon entity not implemented yet)", pos);
    }
}
