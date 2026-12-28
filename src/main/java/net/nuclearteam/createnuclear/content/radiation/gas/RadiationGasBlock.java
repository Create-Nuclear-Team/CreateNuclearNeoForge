package net.nuclearteam.createnuclear.content.radiation.gas;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3f;

/**
 * Radioactive gas block, used for rendering only.
 * <p>
 * The actual concentration lives in the map of {@link RadiationGasManager}: this block is no longer
 * placed in the world by the server. It is used for the fake blocks sent only to the players who
 * enable the visible mode ({@link GasFakeBlocks}); {@link #CONCENTRATION} is then just a display level 1..15.
 */
public class RadiationGasBlock extends Block {
    /** Maximum display level (the actual concentration has no cap). */
    public static final int MAX_CONCENTRATION = 15;
    /** Display level of the block, see {@link #displayLevel(double)}. */
    public static final IntegerProperty CONCENTRATION = IntegerProperty.create("concentration", 1, MAX_CONCENTRATION);
    /** Green dust particle of the gas, shared with the invisible mode ({@link GasParticles}, same package). */
    static final DustParticleOptions DEBUG_PARTICLE = new DustParticleOptions(new Vector3f(0.4F, 1F, 0.2F), 1F);

    public RadiationGasBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(CONCENTRATION, 1));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CONCENTRATION);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    // Like glass: no inner faces between two gas blocks, the cloud renders as a single volume
    @Override
    protected boolean skipRendering(BlockState state, BlockState adjacent, Direction direction) {
        return adjacent.is(this) || super.skipRendering(state, adjacent, direction);
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1.0F;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    /**
     * Cleanup: the manager no longer places gas (the in-memory map is the source of truth), so any gas
     * block on the server side is a leftover from the prototype and is removed.
     * The fake blocks of task 6 only exist on the client: they never receive this tick.
     * Can be removed once no test world contains placed gas anymore.
     */
    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    /**
     * Client-side particles of the block, denser when the concentration is high (1 chance in 2 at 15,
     * 1 in 16 at 1). Also run for the fake blocks of the visible mode: those players get no particle
     * from the server ({@link GasParticles}).
     */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        int c = state.getValue(CONCENTRATION);
        if (random.nextInt(MAX_CONCENTRATION + 2 - c) != 0) return;
        level.addParticle(DEBUG_PARTICLE, pos.getX() + random.nextDouble(), pos.getY() + random.nextDouble(), pos.getZ() + random.nextDouble(), 0, 0, 0);
    }

    /**
     * Decimal concentration (no cap) -> display level 0..15.
     * Only used for rendering (gas block, later fake blocks and particle density);
     * 0 = too weak to be displayed, no block.
     */
    public static int displayLevel(double concentration) {
        return Math.clamp((int) Math.round(concentration), 0, MAX_CONCENTRATION);
    }
}
