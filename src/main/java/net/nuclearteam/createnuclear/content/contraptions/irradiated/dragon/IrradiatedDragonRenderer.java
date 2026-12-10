package net.nuclearteam.createnuclear.content.contraptions.irradiated.dragon;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/**
 * Renderer of the irradiated dragon boss.
 * <ul>
 *     <li>Scale 1.25 (about 20 blocks of wingspan).</li>
 *     <li>{@link AutoGlowingGeoLayer} picks the {@code _glowmask} of the current phase texture.</li>
 *     <li>The death animation handles the fall: no vanilla side rotation.</li>
 * </ul>
 */
public class IrradiatedDragonRenderer extends GeoEntityRenderer<IrradiatedDragon> {
    public IrradiatedDragonRenderer(EntityRendererProvider.Context context) {
        super(context, new IrradiatedDragonModel());
        withScale(1.25f);
        this.shadowRadius = 4.0f;
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }

    @Override
    protected float getDeathMaxRotation(IrradiatedDragon animatable) {
        return 0.0f;
    }
}
