package net.nuclearteam.createnuclear.content.contraptions.irradiated.endcrystal;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;

/** Places an {@link IrradiatedEndCrystal}, same rules as the vanilla {@code EndCrystalItem}. */
public class IrradiatedEndCrystalItem extends Item {

    public IrradiatedEndCrystalItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos clicked = context.getClickedPos();
        BlockState state = level.getBlockState(clicked);
        if (!state.is(Blocks.OBSIDIAN) && !state.is(Blocks.BEDROCK))
            return InteractionResult.FAIL;

        BlockPos above = clicked.above();
        if (!level.isEmptyBlock(above))
            return InteractionResult.FAIL;

        double x = above.getX();
        double y = above.getY();
        double z = above.getZ();
        if (!level.getEntities(null, new AABB(x, y, z, x + 1.0, y + 2.0, z + 1.0)).isEmpty())
            return InteractionResult.FAIL;

        if (level instanceof ServerLevel serverLevel) {
            IrradiatedEndCrystal crystal = new IrradiatedEndCrystal(serverLevel, x + 0.5, y, z + 0.5);
            serverLevel.addFreshEntity(crystal);
            serverLevel.gameEvent(context.getPlayer(), GameEvent.ENTITY_PLACE, above);
            IrradiatedDragonSummoning.tryStart(serverLevel, above);
        }

        context.getItemInHand().shrink(1);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }
}
