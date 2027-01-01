package net.nuclearteam.createnuclear.content.multiblock.pattern;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.nuclearteam.createnuclear.CNBlocks;
import net.nuclearteam.createnuclear.content.multiblock.ReactorAssembler;
import net.nuclearteam.createnuclear.content.multiblock.controller.ReactorControllerBlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.function.BiConsumer;

public class ReactorPattern {
    @FunctionalInterface
    private interface ControllerVisitor {
        boolean visit(BlockPos controllerPos, ReactorControllerBlockEntity entity);
    }


    private boolean isInReactorRange(@Nullable BoundingBox reactorPos, BlockPos blockPos) {
        return reactorPos != null && reactorPos.isInside(blockPos);
    }

    private void scanControllerCandidates(BlockPos blockPos, Level level, ControllerVisitor visitor) {
        BlockPos.MutableBlockPos mutablePos = new BlockPos.MutableBlockPos();
        int baseX = blockPos.getX();
        int baseY = blockPos.getY();
        int baseZ = blockPos.getZ();
        for (int y = baseY - 5; y != baseY + 6; y += 1) {
            for (int x = baseX - 9; x != baseX + 10; x += 1) {
                for (int z = baseZ - 9; z != baseZ + 10; z += 1) {
                    mutablePos.set(x, y, z);
                    if (!level.isLoaded(mutablePos)) continue;
                    if (level.getBlockState(mutablePos).is(CNBlocks.REACTOR_CONTROLLER.get())
                            && level.getBlockEntity(mutablePos) instanceof ReactorControllerBlockEntity entity) {
                        if (visitor.visit(mutablePos.immutable(), entity)) {
                            return;
                        }
                    }
                }
            }
        }
    }

    private BlockPos findControllerPos(BlockPos pos, Level level, BiConsumer<BlockPos, ReactorControllerBlockEntity> onCandidate) {
        BlockPos[] found = {null};

        // Stops at the first in-range candidate: isInReactorRange can only be true for an already
        // assembled controller (getMultiblockPos() is null before assembly), and two assembled
        // reactors can't have overlapping bounding boxes (a block position belongs to at most one
        // structure), so at most one candidate can ever match — stopping there is safe.
        scanControllerCandidates(pos, level, ((controllerPos, entity) -> {
            onCandidate.accept(controllerPos, entity);
            if (isInReactorRange(entity.getMultiblockPos(), pos)) {
                found[0] = controllerPos;
                return true;
            }
            return false;
        }));

        return found[0];
    }

    public void findController(BlockPos blockPos, Level level, boolean first) {
        findControllerPos(blockPos, level, first);
    }

    public BlockPos findControllerPos(BlockPos blockPos, Level level, boolean first){
        return findControllerPos(blockPos, level, (controllerPos, entity) -> {
            boolean inRange = isInReactorRange(entity.getMultiblockPos(), blockPos);
            if (first) {
                if (inRange || !entity.isAssembled()) ReactorAssembler.assemble(controllerPos, level);
            } else if (inRange) {
                ReactorAssembler.disassemble(controllerPos, level);
            }
        });
    }

    public BlockPos findControllerPos(BlockPos blockPos, Level level){
        return findControllerPos(blockPos, level, (controllerPos, entity) -> ReactorAssembler.assemble(controllerPos, level));
    }
}
