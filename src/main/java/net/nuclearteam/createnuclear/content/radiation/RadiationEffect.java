package net.nuclearteam.createnuclear.content.radiation;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.nuclearteam.createnuclear.CreateNuclear;
import net.nuclearteam.createnuclear.content.radiation.capability.RadiationCapability;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.nuclearteam.createnuclear.content.radiation.telemetry.RadiationTelemetry;
import net.nuclearteam.createnuclear.foundation.damageTypes.CNDamageSources;

/**
 * Radiation effect: attribute penalties and damage. Applied by {@code RadiationCapability} from the accumulated dose.
 * The contagion is not carried by the effect: every entity with a dose is a source ({@link EntityRadiationSource}).
 */
public class RadiationEffect extends MobEffect {

    /**
     * Constructs the RadiationEffect with harmful category and color.
     * Also applies attribute modifiers to reduce speed, attack damage, and attack speed.
     */
    public RadiationEffect() {
        super(MobEffectCategory.HARMFUL, 15453236); // Custom color (hex value)


        this.addAttributeModifier(
            Attributes.MOVEMENT_SPEED,
            ResourceLocation.fromNamespaceAndPath(CreateNuclear.MOD_ID, "radiation_movement_speed"),
            -0.2D,
            AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
        );

        this.addAttributeModifier(
            Attributes.ATTACK_DAMAGE,
            ResourceLocation.fromNamespaceAndPath(CreateNuclear.MOD_ID, "radiation_attack_damage"),
            -0.2D,
            AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
        );

        this.addAttributeModifier(
            Attributes.ATTACK_SPEED,
            ResourceLocation.fromNamespaceAndPath(CreateNuclear.MOD_ID, "radiation_attack_speed"),
            -0.2D,
            AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
        );
    }

    /**
     * Radiation damage: {@code 2^amplifier × (1 − resistance)}, every 5 ticks.
     * The anti-radiation suit protects even when already irradiated: each piece (0.25) removes a quarter of the
     * damage. At resistance 1 the effect is not applied at all ({@code RadiationCapability.applyEffects}).
     * Each hit is passed to the telemetry ({@link RadiationTelemetry#onRadiationDamage}) during a session.
     *
     * @param livingEntity The affected living entity.
     * @param amplifier    The strength (level) of the effect.
     */
    @Override
    public boolean applyEffectTick(LivingEntity livingEntity, int amplifier) {
        double resistance = RadiationCapability.getRadiationResistance(livingEntity);
        float requested = 1 << amplifier;
        float damage = (float) (requested * (1.0 - resistance));
        if (damage > 0f) {
            float before = livingEntity.getHealth() + livingEntity.getAbsorptionAmount();
            boolean hit = livingEntity.hurt(CNDamageSources.radiation(livingEntity.level()), damage);
            if (!livingEntity.level().isClientSide && RadiationTelemetry.isRecording()) {
                // Health actually lost: armor, enchantments and effects are applied after the resistance
                float lost = before - (livingEntity.getHealth() + livingEntity.getAbsorptionAmount());
                RadiationTelemetry.onRadiationDamage(livingEntity, requested, damage, hit, lost);
            }
        }

        return true;
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return duration % 5 == 0;
    }
}
