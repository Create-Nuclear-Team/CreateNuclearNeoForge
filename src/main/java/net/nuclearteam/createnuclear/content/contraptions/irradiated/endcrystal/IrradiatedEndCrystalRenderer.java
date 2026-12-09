package net.nuclearteam.createnuclear.content.contraptions.irradiated.endcrystal;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EnderDragonRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

public class IrradiatedEndCrystalRenderer extends GeoEntityRenderer<IrradiatedEndCrystal> {

    /** Vertical offset hardcoded in {@link EnderDragonRenderer#renderCrystalBeams}. */
    private static final float BEAM_Y_OFFSET = 2.0f;

    public IrradiatedEndCrystalRenderer(EntityRendererProvider.Context context) {
        super(context, new IrradiatedEndCrystalModel());
        // Renders textures/entity/irradiated_end_crystal_glowmask.png fullbright.
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
        this.shadowRadius = 0.5f;
    }

    @Override
    public void render(IrradiatedEndCrystal entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight) {
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);

        BlockPos target = entity.getBeamTarget();
        if (target == null)
            return;

        // Same beam as the vanilla End Crystal (see EndCrystalRenderer).
        float dx = (float) (target.getX() + 0.5 - entity.getX());
        float dy = (float) (target.getY() + 0.5 - entity.getY());
        float dz = (float) (target.getZ() + 0.5 - entity.getZ());
        poseStack.pushPose();
        // renderCrystalBeams shifts the whole beam up by BEAM_Y_OFFSET (made for the dragon; the vanilla
        // crystal compensates with EndCrystalRenderer#getY): shift it back so both ends are where we want.
        poseStack.translate(dx, dy - BEAM_Y_OFFSET, dz);
        EnderDragonRenderer.renderCrystalBeams(-dx, -dy + IrradiatedEndCrystal.CRYSTAL_HEIGHT, -dz, partialTick,
            entity.tickCount, poseStack, bufferSource, packedLight);
        poseStack.popPose();
    }

    @Override
    public boolean shouldRender(IrradiatedEndCrystal entity, Frustum frustum, double camX, double camY, double camZ) {
        if (super.shouldRender(entity, frustum, camX, camY, camZ))
            return true;
        BlockPos target = entity.getBeamTarget();
        return target != null && frustum.isVisible(new AABB(target.getCenter(), entity.position()));
    }
}
