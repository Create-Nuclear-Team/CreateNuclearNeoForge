package net.nuclearteam.createnuclear.content.potato;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Renders a {@link StuckRodEntity} like the flying projectile (Create's {@code TowardMotion} render mode),
 * so the rod keeps the orientation it had in flight.
 * <p>
 * Rods planted in an entity are rendered by {@link StuckRodLayer}, anchored to its model. This renderer
 * only draws them when the layer cannot (model it cannot read), placed on the hitbox.
 */
public class StuckRodRenderer extends EntityRenderer<StuckRodEntity> {

    /** Ticks left to the layer to anchor a rod before falling back to the hitbox placement. */
    private static final int ANCHOR_GRACE_TICKS = 3;

    public StuckRodRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(StuckRodEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource bufferSource, int packedLight) {
        ItemStack item = entity.getItem();
        if (item.isEmpty())
            return;

        poseStack.pushPose();
        if (entity.isAttached()) {
            Entity target = entity.getTarget();
            if (target == null || !useHitboxFallback(entity)) {
                poseStack.popPose();
                return;
            }
            // Follow the target every frame instead of the rod's own tick-lagged position.
            Vec3 rodPos = entity.getPosition(partialTick);
            Vec3 delta = entity.getAttachedPosition(target, partialTick).subtract(rodPos);
            poseStack.translate(delta.x, delta.y, delta.z);
        }
        renderRod(poseStack, bufferSource, packedLight, item, entity.getDirection(partialTick), entity.getId(), entity.level());
        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    private static boolean useHitboxFallback(StuckRodEntity entity) {
        return switch (entity.anchor.state) {
            case RESOLVED -> false;
            case UNSUPPORTED -> true;
            case UNKNOWN -> entity.tickCount > ANCHOR_GRACE_TICKS;
        };
    }

    /**
     * Draws the rod centered on the current pose origin, pointing to {@code direction}. Same transform as
     * {@code AllPotatoProjectileRenderModes.TowardMotion} with spin 0.
     */
    static void renderRod(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, ItemStack item,
                          Vec3 direction, int seed, Level level) {
        float horizontal = Mth.sqrt((float) (direction.x * direction.x + direction.z * direction.z));
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees((float) (Mth.atan2(direction.x, direction.z) * Mth.RAD_TO_DEG)));
        poseStack.mulPose(Axis.XP.rotationDegrees(270 + (float) (Mth.atan2(direction.y, -horizontal) * Mth.RAD_TO_DEG)));
        poseStack.mulPose(Axis.YP.rotationDegrees(Math.floorMod(seed * 31, 360)));
        poseStack.mulPose(Axis.ZP.rotationDegrees(-CNPotatoProjectileTypes.ROD_SPRITE_ANGLE));
        Minecraft.getInstance().getItemRenderer().renderStatic(item, ItemDisplayContext.GROUND, packedLight,
            OverlayTexture.NO_OVERLAY, poseStack, bufferSource, level, seed);
        poseStack.popPose();
    }

    @SuppressWarnings("deprecation")
    @Override
    public ResourceLocation getTextureLocation(StuckRodEntity entity) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
