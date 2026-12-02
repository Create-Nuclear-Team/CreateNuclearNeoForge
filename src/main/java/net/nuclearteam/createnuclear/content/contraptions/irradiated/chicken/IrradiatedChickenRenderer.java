package net.nuclearteam.createnuclear.content.contraptions.irradiated.chicken;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.MethodsReturnNonnullByDefault;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.nuclearteam.createnuclear.CreateNuclear;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

import javax.annotation.Nullable;
import javax.annotation.ParametersAreNonnullByDefault;

/**
 * GeckoLib renderer of the irradiated chicken (stage 3 model). Resources follow the
 * DefaultedEntityGeoModel conventions (geo/entity, animations/entity, textures/entity) and the
 * "_glowmask" texture is drawn at full brightness by AutoGlowingGeoLayer.
 */
@OnlyIn(Dist.CLIENT)
@MethodsReturnNonnullByDefault
@ParametersAreNonnullByDefault
public class IrradiatedChickenRenderer extends GeoEntityRenderer<IrradiatedChicken> {
    private static final float BABY_SCALE = 0.5F;

    public IrradiatedChickenRenderer(EntityRendererProvider.Context context) {
        // true: the "head" bone follows where the chicken looks
        super(context, new DefaultedEntityGeoModel<>(CreateNuclear.asResource("irradiated_chicken_stage3"), true));
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
        this.shadowRadius = 0.3F;
    }

    /** GeckoLib does not shrink babies by itself (vanilla AgeableListModel did). */
    @Override
    public void preRender(PoseStack poseStack, IrradiatedChicken animatable, BakedGeoModel model,
                          @Nullable MultiBufferSource bufferSource, @Nullable VertexConsumer buffer, boolean isReRender,
                          float partialTick, int packedLight, int packedOverlay, int colour) {
        super.preRender(poseStack, animatable, model, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay, colour);
        if (!isReRender && animatable.isBaby())
            poseStack.scale(BABY_SCALE, BABY_SCALE, BABY_SCALE);
    }

    /** The death animation lays the chicken down itself: no vanilla side rotation. */
    @Override
    protected float getDeathMaxRotation(IrradiatedChicken animatable) {
        return 0.0F;
    }
}
