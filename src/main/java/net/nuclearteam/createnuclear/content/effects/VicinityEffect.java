package net.nuclearteam.createnuclear.content.effects;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.*;

public abstract class VicinityEffect extends MobEffect {
    private final UnaryOperator<Integer> areaSize;
    private final Predicate<LivingEntity> filter;

    private long lastCleanup = 0L;

    // Stores the GameTime tick when the cooldown expires for each entity
    private final Map<UUID, Long> cooldowns = new HashMap<>();

    protected VicinityEffect(MobEffectCategory category, int color, UnaryOperator<Integer> areaSize, Predicate<LivingEntity> filter) {
        super(category, color);

        this.areaSize = areaSize;
        this.filter = filter;
    }

    @Override
    public boolean applyEffectTick(LivingEntity entity, int amplifier) {
        long currentTime = entity.level().getGameTime();

        if (currentTime - lastCleanup > 1200) {
            cooldowns.values().removeIf(expiry -> expiry < currentTime);
            lastCleanup = currentTime;
        }

        List<Entity> nearbyEntities = entity.level().getEntities(
            entity,
            entity.getBoundingBox().inflate(areaSize.apply(amplifier)),
            e -> e instanceof LivingEntity target && filter.test(target)
        );

        for (Entity nearbyEntity : nearbyEntities) {
            LivingEntity nearby = (LivingEntity) nearbyEntity;
            UUID entityUuid = nearby.getUUID();

            // Check if the cooldown has expired
            if (currentTime >= cooldowns.getOrDefault(entityUuid, 0L)) {
                onContaminate(entity, nearby);

                // Set a 100-tick (5 seconds) cooldown before refreshing the effect again
                cooldowns.put(entityUuid, currentTime + 100);
            }
        }
        return true;
    }

    /**
     * Called for each eligible nearby entity once its cooldown expires. Each subclass
     * decides how it actually delivers the effect (e.g. RadiationEffect feeds the dose
     * into RadiationCapability rather than adding a MobEffect directly).
     *
     * @param carrier the entity holding the effect
     * @param nearby  the entity being contaminated
     */
    protected abstract void onContaminate(LivingEntity carrier, LivingEntity nearby);

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return duration % 5 == 0;
    }
}
