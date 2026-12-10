package net.nuclearteam.createnuclear.content.radiation;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.nuclearteam.createnuclear.CNEffects;
import net.nuclearteam.createnuclear.CreateNuclear;
import net.nuclearteam.createnuclear.content.effects.VicinityEffect;
import net.nuclearteam.createnuclear.content.radiation.capability.RadiationCapability;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.nuclearteam.createnuclear.foundation.damageTypes.CNDamageSources;

public class RadiationEffect extends VicinityEffect {
    /**
     * Contagion rate passed on per Radiation level of the carrier: Radiation I gives 1, IV gives 4.
     * Capped by {@code contagion_coefficient} (see {@link RadiationCapability#applyEntityContagion}).
     * Temporary form until task 2, part 3 (irradiated entity = spatial source).
     */
    private static final double CONTAGION_RATE_PER_LEVEL = 1.0;

    /**
     * Constructs the RadiationEffect with harmful category and color.
     * Also applies attribute modifiers to reduce speed, attack damage, and attack speed.
     */
    public RadiationEffect() {
        super(MobEffectCategory.HARMFUL, 15453236,
            amplifier -> 10,
            RadiationCapability::canBeIrradiated); // Custom color (hex value)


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

    @Override
    protected void onContaminate(LivingEntity carrier, LivingEntity nearby) {
        MobEffectInstance effect = carrier.getEffect(CNEffects.RADIATION);
        int level = effect != null ? effect.getAmplifier() + 1 : 1;
        RadiationCapability.applyEntityContagion(nearby, CONTAGION_RATE_PER_LEVEL * level, carrier);
    }

    /**
     * Radiation damage: {@code 2^amplifier × (1 − resistance)}, every 5 ticks.
     * The anti-radiation suit protects even when already irradiated: each piece (0.25) removes a quarter of the
     * damage. At resistance 1 the effect is not applied at all ({@code RadiationCapability.applyEffects}).
     *
     * @param livingEntity The affected living entity.
     * @param amplifier    The strength (level) of the effect.
     */
    @Override
    public boolean applyEffectTick(LivingEntity livingEntity, int amplifier) {
        super.applyEffectTick(livingEntity, amplifier);

        double resistance = RadiationCapability.getRadiationResistance(livingEntity);
        float damage = (float) ((1 << amplifier) * (1.0 - resistance));
        if (damage > 0f) {
            livingEntity.hurt(CNDamageSources.radiation(livingEntity.level()), damage);
        }

        return true;
    }
}
