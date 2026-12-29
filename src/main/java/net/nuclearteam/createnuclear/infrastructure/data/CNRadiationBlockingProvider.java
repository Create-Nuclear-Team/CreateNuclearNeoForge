package net.nuclearteam.createnuclear.infrastructure.data;

import com.tterrag.registrate.util.entry.BlockEntry;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.data.DataMapProvider;
import net.nuclearteam.createnuclear.CNBlocks;
import net.nuclearteam.createnuclear.content.radiation.RadiationBlocking;

import java.util.concurrent.CompletableFuture;

/**
 * Starting values of the {@code createnuclear:radiation_blocking} data map.
 * <p>
 * Scale: {@link RadiationBlocking#BASE} (15, any stone-like block, not listed) fully stops a strength-15 source.
 * Light blocks (plants, torches) are listed at 0 rather than special-cased in code.
 * Starting points only, to tune with the telemetry ({@code entity_blocked}, gas {@code blocked}).
 * <p>
 * A block should get a single value: avoid listing a block both directly and through one of its tags.
 */
public class CNRadiationBlockingProvider extends DataMapProvider {
    protected CNRadiationBlockingProvider(PackOutput packOutput, CompletableFuture<HolderLookup.Provider> lookupProvider) {
        super(packOutput, lookupProvider);
    }

    /** Same blocking value for every block of these tags. */
    @SafeVarargs
    private static void tags(Builder<RadiationBlocking, Block> map, double value, TagKey<Block>... tags) {
        for (TagKey<Block> tag : tags) map.add(tag, new RadiationBlocking(value), false);
    }

    /** Same blocking value for these vanilla blocks. */
    private static void blocks(Builder<RadiationBlocking, Block> map, double value, Block... blocks) {
        for (Block block : blocks) map.add(block.builtInRegistryHolder(), new RadiationBlocking(value), false);
    }

    /** Same blocking value for these mod blocks (by id: the entries may not be resolved during datagen). */
    @SafeVarargs
    private static void modBlocks(Builder<RadiationBlocking, Block> map, double value, BlockEntry<? extends Block>... blocks) {
        for (BlockEntry<? extends Block> block : blocks) map.add(block.getId(), new RadiationBlocking(value), false);
    }

    @Override
    protected void gather(HolderLookup.Provider provider) {
        DataMapProvider.Builder<RadiationBlocking, Block> map = builder(RadiationBlocking.DATA_MAP);

        // Let everything through: plants, torches, rails
        tags(map, 0, BlockTags.FLOWERS, BlockTags.SAPLINGS, BlockTags.CROPS, BlockTags.RAILS);
        blocks(map, 0, Blocks.SHORT_GRASS, Blocks.TALL_GRASS, Blocks.FERN, Blocks.LARGE_FERN,
                Blocks.DEAD_BUSH, Blocks.TORCH, Blocks.WALL_TORCH, Blocks.VINE, Blocks.SNOW);

        // Light blocks
        tags(map, 1, BlockTags.LEAVES, BlockTags.WOOL, Tags.Blocks.GLASS_PANES);
        // Also contains the reinforced glass (listed below): its direct value must win, to check in game
        tags(map, 2, Tags.Blocks.GLASS_BLOCKS);
        blocks(map, 4, Blocks.WATER);

        // Wood and loose ground
        tags(map, 5, BlockTags.PLANKS);
        tags(map, 6, BlockTags.LOGS);
        tags(map, 8, BlockTags.DIRT, BlockTags.SAND);

        // Partial wooden blocks: thinner than a plank
        tags(map, 3, BlockTags.WOODEN_SLABS, BlockTags.WOODEN_STAIRS);
        tags(map, 1, BlockTags.WOODEN_FENCES, BlockTags.FENCE_GATES, BlockTags.WOODEN_DOORS, BlockTags.WOODEN_TRAPDOORS);
        blocks(map, 10, Blocks.LAVA);

        // Dense blocks (stone = BASE, not listed)
        blocks(map, 25, Blocks.OBSIDIAN);
        blocks(map, 30, Blocks.IRON_BLOCK);

        // Mod blocks
        modBlocks(map, 40, CNBlocks.STEEL_BLOCK);
        modBlocks(map, 80, CNBlocks.REINFORCED_GLASS);
        modBlocks(map, 100, CNBlocks.LEAD_BLOCK, CNBlocks.REACTOR_CASING);
    }
}
