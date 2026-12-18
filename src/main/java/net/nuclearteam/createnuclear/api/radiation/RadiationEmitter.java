package net.nuclearteam.createnuclear.api.radiation;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What a block emits as radioactive gas. Declared per block in {@link RadiationEmitters}.
 * <p>
 * One instance is shared by every block of the same type: keep no per-position state in it, read it from
 * the level (block state, block entity).
 */
@FunctionalInterface
public interface RadiationEmitter {
    /**
     * Current strength of the emitter at this position. Server side, position loaded.
     *
     * @return strength of the source, in the unit of the blocking values; 0 = does not emit for now
     */
    int getStrength(ServerLevel level, BlockPos pos, BlockState state);
}
