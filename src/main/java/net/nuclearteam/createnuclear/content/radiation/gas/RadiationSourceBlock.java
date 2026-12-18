package net.nuclearteam.createnuclear.content.radiation.gas;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * WIP / debug: radioactive gas source. Right-click to change the strength (1..15).
 * <p>
 * Registration with {@link RadiationGasManager}: onPlace (placement and strength change,
 * called on every state change of the block), onRemove (removal). Sources are saved
 * by the manager (SavedData).
 * <p>
 * Declared in {@code RadiationEmitters} (see {@code CNBlocks}): the manager reads {@link #STRENGTH}
 * from there on every update.
 */
public class RadiationSourceBlock extends Block {
    public static final IntegerProperty STRENGTH = IntegerProperty.create("strength", 1, RadiationGasBlock.MAX_CONCENTRATION);

    public RadiationSourceBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(STRENGTH, RadiationGasBlock.MAX_CONCENTRATION));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(STRENGTH);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        if (level instanceof ServerLevel server) {
            RadiationGasManager.get(server).setSource(server, pos, state.getValue(STRENGTH));
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel server)
            RadiationGasManager.get(server).removeSource(server, pos);
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        int next = state.getValue(STRENGTH) % RadiationGasBlock.MAX_CONCENTRATION + 1;
        if (!level.isClientSide) {
            level.setBlock(pos, state.setValue(STRENGTH, next), Block.UPDATE_ALL);
            player.displayClientMessage(Component.literal("Radiation source strength: " + next), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
