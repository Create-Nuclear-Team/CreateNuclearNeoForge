package net.nuclearteam.createnuclear.content.radiation.telemetry;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.nuclearteam.createnuclear.CreateNuclear;

import java.util.Locale;

/**
 * Game events of the {@value RadiationTelemetryModule#ID} module that the radiation code does not see: deaths and
 * entities leaving their level. They close the irradiation and contagion episodes, which would otherwise stay open in
 * memory until the end of the session. Server side only, and nothing is done outside a session.
 */
@EventBusSubscriber(modid = CreateNuclear.MOD_ID)
public final class RadiationTelemetryEvents {
    private RadiationTelemetryEvents() {}

    /**
     * Lowest priority, and cancelled events are not received: a death prevented by another mod is not counted.
     * A totem of undying is checked before this event, so it never reaches it.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide || !RadiationTelemetry.isRecording()) return;
        RadiationTelemetry.onDeath(entity, event.getSource());
    }

    /**
     * Despawn, chunk unload, player logout. Ignored: a change of dimension (the entity goes on, same UUID) and an
     * entity without a removal reason. After a death the episodes are already closed: nothing happens.
     */
    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide || !RadiationTelemetry.isRecording()) return;
        if (!(event.getEntity() instanceof LivingEntity living)) return;
        Entity.RemovalReason reason = living.getRemovalReason();
        if (reason == null || reason == Entity.RemovalReason.CHANGED_DIMENSION) return;
        RadiationTelemetry.onRemoved(living, reason.name().toLowerCase(Locale.ROOT));
    }
}
