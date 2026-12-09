package net.nuclearteam.createnuclear.foundation.mixin.client;

import net.minecraft.client.model.AgeableListModel;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Exposes the parts and baby transforms of {@link AgeableListModel}, so {@code StuckRodLayer} can pose its
 * cubes exactly like {@link AgeableListModel#renderToBuffer}. An accessor rather than an access transformer:
 * the methods are overridden as protected by vanilla subclasses, which a public AT would break.
 */
@Mixin(AgeableListModel.class)
public interface AgeableListModelAccessor {
    @Invoker("headParts")
    Iterable<ModelPart> createnuclear$headParts();

    @Invoker("bodyParts")
    Iterable<ModelPart> createnuclear$bodyParts();

    @Accessor("scaleHead")
    boolean createnuclear$scaleHead();

    @Accessor("babyYHeadOffset")
    float createnuclear$babyYHeadOffset();

    @Accessor("babyZHeadOffset")
    float createnuclear$babyZHeadOffset();

    @Accessor("babyHeadScale")
    float createnuclear$babyHeadScale();

    @Accessor("babyBodyScale")
    float createnuclear$babyBodyScale();

    @Accessor("bodyYOffset")
    float createnuclear$bodyYOffset();
}
