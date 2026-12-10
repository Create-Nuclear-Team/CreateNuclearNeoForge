package net.nuclearteam.createnuclear.content.contraptions.irradiated.dragon;

import net.minecraft.resources.ResourceLocation;
import net.nuclearteam.createnuclear.CreateNuclear;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;

/**
 * One model for the 3 fight phases:
 * <ul>
 *     <li>the texture follows the phase ({@code irradiated_dragon_phase1/2/3.png}, each with its {@code _glowmask});</li>
 *     <li>bones named {@code mutation_p2_*} are shown from phase 2, {@code mutation_p3_*} from phase 3,
 *     {@code mutation_p1_*} are always visible.</li>
 * </ul>
 */
public class IrradiatedDragonModel extends GeoModel<IrradiatedDragon> {
    private static final ResourceLocation GEO = CreateNuclear.asResource("geo/entity/irradiated_dragon.geo.json");
    private static final ResourceLocation ANIMATIONS = CreateNuclear.asResource("animations/entity/irradiated_dragon.animation.json");
    private static final ResourceLocation[] TEXTURES = {
        CreateNuclear.asResource("textures/entity/irradiated_dragon_phase1.png"),
        CreateNuclear.asResource("textures/entity/irradiated_dragon_phase2.png"),
        CreateNuclear.asResource("textures/entity/irradiated_dragon_phase3.png")
    };

    @Override
    public ResourceLocation getModelResource(IrradiatedDragon animatable) {
        return GEO;
    }

    @Override
    public ResourceLocation getTextureResource(IrradiatedDragon animatable) {
        return TEXTURES[Math.max(1, Math.min(3, animatable.getPhase())) - 1];
    }

    @Override
    public ResourceLocation getAnimationResource(IrradiatedDragon animatable) {
        return ANIMATIONS;
    }

    @Override
    public void setCustomAnimations(IrradiatedDragon animatable, long instanceId, AnimationState<IrradiatedDragon> animationState) {
        super.setCustomAnimations(animatable, instanceId, animationState);
        int phase = animatable.getPhase();
        for (GeoBone bone : getAnimationProcessor().getRegisteredBones()) {
            String name = bone.getName();
            if (name.startsWith("mutation_p2"))
                bone.setHidden(phase < 2);
            else if (name.startsWith("mutation_p3"))
                bone.setHidden(phase < 3);
        }
    }
}
