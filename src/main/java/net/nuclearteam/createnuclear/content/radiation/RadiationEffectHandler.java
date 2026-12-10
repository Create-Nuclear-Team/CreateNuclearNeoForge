package net.nuclearteam.createnuclear.content.radiation;

import com.simibubi.create.api.effect.OpenPipeEffectHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.fluids.FluidStack;
import net.nuclearteam.createnuclear.content.radiation.capability.RadiationCapability;

import java.util.List;

public class RadiationEffectHandler implements OpenPipeEffectHandler {
    /** Radiation rate while in the leak of an open pipe of uranium. Refreshed every 5 ticks. */
    private static final double PIPE_LEAK_RATE = 20.0D;

    @Override
    public void apply(Level level, AABB area, FluidStack fluid) {
        if (level.getGameTime() % 5 != 0) return;

        List<LivingEntity> entities = level.getEntitiesOfClass(LivingEntity.class, area, LivingEntity::isAffectedByPotions);
        for (LivingEntity entity : entities) {
            if (!RadiationCapability.canBeIrradiated(entity)) continue;
            RadiationCapability.applyContactRate(entity, PIPE_LEAK_RATE, ContagionOrigin.PIPE_LEAK);
        }
    }
}
