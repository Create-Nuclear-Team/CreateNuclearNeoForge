package net.nuclearteam.createnuclear.foundation.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.nuclearteam.createnuclear.content.radiation.gas.RadiationGasManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tells the radioactive gas about every block change of a server level, so the cache of stable clouds can drop a search a change affects.
 * {@code onBlockStateChange} is called by every {@code setBlock}, whatever changed the block, unlike the
 * NeoForge block events (pistons, fluids, explosions and contraptions would be missed).
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin {
    @Inject(method = "onBlockStateChange", at = @At("TAIL"))
    private void CN$onBlockStateChange(BlockPos pos, BlockState oldState, BlockState newState, CallbackInfo ci) {
        RadiationGasManager.onBlockStateChange((ServerLevel) (Object) this, pos, oldState, newState);
    }
}
