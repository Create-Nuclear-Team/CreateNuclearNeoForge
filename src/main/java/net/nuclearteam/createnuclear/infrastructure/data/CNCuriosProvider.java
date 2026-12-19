package net.nuclearteam.createnuclear.infrastructure.data;

import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.data.ExistingFileHelper;
import net.nuclearteam.createnuclear.CreateNuclear;
import top.theillusivec4.curios.api.CuriosDataProvider;

import java.util.concurrent.CompletableFuture;

/**
 * Generates the Curios data: declares the Geiger counter slot and gives it to the player.
 * The items it accepts are listed in {@link CreateNuclearRegistrateTags}.
 * <p>
 * Curios must be installed when running the datagen ({@code enable_curios=true} in gradle.properties).
 */
public class CNCuriosProvider extends CuriosDataProvider {
    /** Slot id. Also the name of the item tag ({@code curios:geiger_counter}) listing what the slot accepts. */
    public static final String GEIGER_SLOT = "geiger_counter";

    public CNCuriosProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> registries,
                            ExistingFileHelper fileHelper) {
        super(CreateNuclear.MOD_ID, output, fileHelper, registries);
    }

    @Override
    public void generate(HolderLookup.Provider registries, ExistingFileHelper fileHelper) {
        createSlot(GEIGER_SLOT)
                .size(1)
                .order(185) // right after the Curios belt slot (180)
                .icon(CreateNuclear.asResource("item/equipement/empty_geiger_counter"))
                // Only accept the items of the tag named after the slot
                .addValidator(ResourceLocation.fromNamespaceAndPath("curios", "tag"));

        createEntities("player")
                .addPlayer()
                .addSlots(GEIGER_SLOT)
        ;
    }
}
