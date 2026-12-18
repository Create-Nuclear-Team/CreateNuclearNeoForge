package net.nuclearteam.createnuclear.api.radiation;

import com.simibubi.create.api.registry.SimpleRegistry;
import com.tterrag.registrate.builders.BlockBuilder;
import com.tterrag.registrate.util.nullness.NonNullUnaryOperator;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/**
 * Registry of the blocks that emit radioactive gas ("who emits what").
 * <p>
 * Blocks only: irradiated entities are handled by {@code EntityRadiationSource}, items and biomes by
 * {@link RadiationRegistry}.
 */
public class RadiationEmitters {
    /** Block -> what it emits. A block that is not listed does not emit. */
    public static final SimpleRegistry<Block, RadiationEmitter> EMITTERS = SimpleRegistry.create();

    /** @return the emitter declared for this block, {@code null} if it does not emit */
    @Nullable
    public static RadiationEmitter get(BlockState state) {
        return EMITTERS.get(state.getBlock());
    }

    /**
     * Registrate transform for an emitter of constant strength: {@code .transform(radiationEmitter(15))}.
     *
     * @param strength strength of the source, must be positive
     */
    public static <B extends Block, P> NonNullUnaryOperator<BlockBuilder<B, P>> radiationEmitter(int strength) {
        if (strength <= 0) throw new IllegalArgumentException("Radiation emitter strength must be positive: " + strength);
        return radiationEmitter((level, pos, state) -> strength);
    }

    /**
     * Registrate transform for an emitter whose strength is computed (block state, block entity...).
     *
     * @param emitter shared by every block of this type
     */
    public static <B extends Block, P> NonNullUnaryOperator<BlockBuilder<B, P>> radiationEmitter(RadiationEmitter emitter) {
        return builder -> builder.onRegister(block -> EMITTERS.register(block, emitter));
    }
}
