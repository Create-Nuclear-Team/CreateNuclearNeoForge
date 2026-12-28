package net.nuclearteam.createnuclear.content.radiation;

import com.simibubi.create.api.effect.OpenPipeEffectHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.fluids.FluidStack;
import net.nuclearteam.createnuclear.content.radiation.capability.RadiationCapability;
import net.nuclearteam.createnuclear.infrastructure.config.CNConfigs;

import java.util.List;

/**
 * Leak of an open pipe of uranium fluid: the living entities in the leak receive a contact rate
 * ({@code contact_rate_pipe_leak} of the server config, see {@link RadiationCapability#applyContactRate}).
 */
public class RadiationEffectHandler implements OpenPipeEffectHandler {
    @Override
    public void apply(Level level, AABB area, FluidStack fluid) {
        // Refreshed every 5 ticks: within CONTACT_HOLD_TICKS (10), so the contact rate does not drop in between
        if (level.getGameTime() % 5 != 0) return;

        List<LivingEntity> entities = level.getEntitiesOfClass(LivingEntity.class, area, LivingEntity::isAffectedByPotions);
        for (LivingEntity entity : entities) {
            if (!RadiationCapability.canBeIrradiated(entity)) continue;
            RadiationCapability.applyContactRate(entity, CNConfigs.server().radiation.contactRatePipeLeak.get(), ContagionOrigin.PIPE_LEAK);
        }
    }
}
