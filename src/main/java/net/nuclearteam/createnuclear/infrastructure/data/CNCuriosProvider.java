package net.nuclearteam.createnuclear.infrastructure.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;
import net.nuclearteam.createnuclear.CreateNuclear;

import java.util.concurrent.CompletableFuture;

/**
 * Generates the Curios data: declares the Geiger counter slot and gives it to the player.
 * The items it accepts are listed in {@link CreateNuclearRegistrateTags}.
 * <p>
 * Written as plain JSON, without any Curios class: the datagen gives the same files whether Curios
 * is installed or not ({@code enable_curios} in gradle.properties). Without Curios, the game simply
 * ignores {@code data/createnuclear/curios}. The format is the one of Curios' own
 * {@code CuriosDataProvider}: keys are sorted by {@link DataProvider#saveStable}, as before.
 */
public class CNCuriosProvider implements DataProvider {
    /** Slot id. Also the name of the item tag ({@code curios:geiger_counter}) listing what the slot accepts. */
    public static final String GEIGER_SLOT = "geiger_counter";

    /** {@code data/<namespace>/curios/slots/<slot>.json}: declares a slot. */
    private final PackOutput.PathProvider slots;
    /** {@code data/<namespace>/curios/entities/<name>.json}: gives slots to entities. */
    private final PackOutput.PathProvider entities;

    public CNCuriosProvider(PackOutput output) {
        this.slots = output.createPathProvider(PackOutput.Target.DATA_PACK, "curios/slots");
        this.entities = output.createPathProvider(PackOutput.Target.DATA_PACK, "curios/entities");
    }

    /** Writes the Geiger counter slot and gives it to the player. */
    @Override
    public CompletableFuture<?> run(CachedOutput cache) {
        JsonObject slot = new JsonObject();
        slot.addProperty("icon", CreateNuclear.asResource("item/equipement/empty_geiger_counter").toString());
        slot.addProperty("order", 185); // right after the Curios belt slot (180)
        slot.addProperty("size", 1);
        // Only accept the items of the tag named after the slot
        slot.add("validators", array("curios:tag"));

        JsonObject player = new JsonObject();
        player.add("entities", array("minecraft:player"));
        player.add("slots", array(GEIGER_SLOT));

        return CompletableFuture.allOf(
                DataProvider.saveStable(cache, slot, slots.json(CreateNuclear.asResource(GEIGER_SLOT))),
                DataProvider.saveStable(cache, player, entities.json(CreateNuclear.asResource("player")))
        );
    }

    /** JSON array holding a single string. */
    private static JsonArray array(String value) {
        JsonArray array = new JsonArray();
        array.add(value);
        return array;
    }

    @Override
    public String getName() {
        return "Curios slots: " + CreateNuclear.MOD_ID;
    }
}
