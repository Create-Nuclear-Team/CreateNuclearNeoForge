package net.nuclearteam.createnuclear.foundation.data.recipe;

import com.simibubi.create.api.data.recipe.SequencedAssemblyRecipeGen;
import com.simibubi.create.content.kinetics.deployer.DeployerApplicationRecipe;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.world.item.Items;
import net.nuclearteam.createnuclear.CNBlocks;
import net.nuclearteam.createnuclear.CNItems;
import net.nuclearteam.createnuclear.CreateNuclear;

import java.util.concurrent.CompletableFuture;

public class CNSequencedAssemblyRecipeGen extends SequencedAssemblyRecipeGen {

    GeneratedRecipe
        ENRICHED_SOUL_SOIL = create("enriched_soul_soil", b -> b
            .require(Items.SOUL_SOIL)
            .transitionTo(Items.SOUL_SOIL)
            .addOutput(CNBlocks.ENRICHED_SOUL_SOIL, 120)
            .loops(5)
            .addStep(DeployerApplicationRecipe::new, rb -> rb.require(CNItems.YELLOWCAKE))
    );


    public CNSequencedAssemblyRecipeGen(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
        super(output, registries, CreateNuclear.MOD_ID);
    }
}
