package net.nuclearteam.createnuclear.content.contraptions.irradiated.endcrystal;

import net.nuclearteam.createnuclear.CreateNuclear;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;

/**
 * Resolves {@code geo/entity/irradiated_end_crystal.geo.json},
 * {@code animations/entity/irradiated_end_crystal.animation.json} and
 * {@code textures/entity/irradiated_end_crystal.png}.
 */
public class IrradiatedEndCrystalModel extends DefaultedEntityGeoModel<IrradiatedEndCrystal> {
    public IrradiatedEndCrystalModel() {
        super(CreateNuclear.asResource("irradiated_end_crystal"));
    }
}
