package net.nuclearteam.createnuclear.content.radiation;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;
import net.nuclearteam.createnuclear.CreateNuclear;

/**
 * Radiation blocking value of a block: strength lost by a radiation going through it.
 * <p>
 * Same unit as the strength of the sources: a source of strength 40 behind a plank (10) acts as a
 * source of 30. Values add up along a path; the radiation stops when the remaining strength reaches 0.
 * <p>
 * Values come from the data map {@code createnuclear:radiation_blocking}
 * ({@code data/createnuclear/data_maps/block/radiation_blocking.json}), by block or by tag, editable
 * by datapack or KubeJS. Air blocks nothing; any other block not listed blocks {@link #BASE}.
 * Server side only: the map is not synced to clients.
 *
 * @param value strength removed by one block, 0 or more
 */
public record RadiationBlocking(double value) {
    /**
     * Blocking of a block missing from the data map (air excepted). A constant, not a config key: admins already set
     * any block through the data map.
     */
    public static final double BASE = 15.0;

    /** A blocking value: 0 or more. */
    private static final Codec<Double> VALUE_CODEC = Codec.doubleRange(0, Double.MAX_VALUE);

    /** Reads the short form {@code 10} or {@code {"value": 10}}; always writes the short form (one line per entry). */
    public static final Codec<RadiationBlocking> CODEC = Codec.withAlternative(
            VALUE_CODEC.xmap(RadiationBlocking::new, RadiationBlocking::value),
            RecordCodecBuilder.create(i -> i.group(
                    VALUE_CODEC.fieldOf("value").forGetter(RadiationBlocking::value)
            ).apply(i, RadiationBlocking::new))
    );

    /** Data map {@code createnuclear:radiation_blocking}, on blocks. Registered by {@link #registerDataMap}. */
    public static final DataMapType<Block, RadiationBlocking> DATA_MAP = DataMapType.builder(
            CreateNuclear.asResource("radiation_blocking"), Registries.BLOCK, CODEC
    ).build();

    /**
     * Strength removed by this block.
     *
     * @return 0 for air, the data map value if the block is listed, {@link #BASE} otherwise
     */
    public static double of(BlockState state) {
        if (state.isAir()) return 0;
        RadiationBlocking blocking = state.getBlockHolder().getData(DATA_MAP);
        return blocking != null ? blocking.value() : BASE;
    }

    /** Registers the data map; listener on the mod event bus (see {@code CreateNuclear#onCtor}). */
    public static void registerDataMap(RegisterDataMapTypesEvent event) {
        event.register(DATA_MAP);
    }
}
