package net.nuclearteam.createnuclear.content.radiation.gas;

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.registries.datamaps.DataMapsUpdatedEvent;
import net.nuclearteam.createnuclear.CreateNuclear;
import net.nuclearteam.createnuclear.api.radiation.RadiationEmitter;
import net.nuclearteam.createnuclear.api.radiation.RadiationEmitters;
import net.nuclearteam.createnuclear.content.radiation.telemetry.GasTelemetry;
import net.nuclearteam.createnuclear.content.radiation.telemetry.RadiationTelemetry;
import net.nuclearteam.createnuclear.infrastructure.config.CNConfigs;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Radioactive gas manager, one per dimension.
 * <p>
 * Every {@link #UPDATE_INTERVAL} ticks, it advances each cloud ({@link RadiationCloud}) and combines
 * their concentrations into an in-memory map, following the mode chosen in the config
 * ({@link GasOverlapMode}: max or sum).
 * <p>
 * This map is the source of truth: no gas block is placed in the world. The gas is invisible;
 * display (particles, fake blocks) is handled separately (task 6).
 * <p>
 * It is a {@link SavedData}: Minecraft loads, saves and unloads it with the dimension
 * (file {@code data/createnuclear_radiation_gas.dat} of each dimension, one instance per
 * {@code ServerLevel}). Only the sources are saved (position, strength, progress);
 * the concentration map is recomputed on the first update after loading.
 */
@EventBusSubscriber(modid = CreateNuclear.MOD_ID)
public class RadiationGasManager extends SavedData {
    /** Name of the save file ({@code createnuclear_radiation_gas}), in the data/ folder of each dimension. */
    private static final String DATA_NAME = String.join("_", CreateNuclear.MOD_ID, "radiation", "gas");
    /** NBT key of the source list. */
    private static final String TAG_SOURCES = "sources";

    /** Creation (empty) and reading from disk; DataFixTypes.LEVEL: same choice as PersistentIrradiatedZones. */
    private static final SavedData.Factory<RadiationGasManager> FACTORY = new SavedData.Factory<>(RadiationGasManager::new, RadiationGasManager::load, DataFixTypes.LEVEL);

    /** Interval between two gas updates, in ticks (20 = 1 second). */
    private static final int UPDATE_INTERVAL = 20;
    /** WIP: particles sent by the server to see the invisible cloud (replaced by task 6). */
    private static final boolean DEBUG_PARTICLES = true;

    /** Active clouds, indexed by the position of their source. Saved. */
    private final Map<BlockPos, RadiationCloud> clouds = new HashMap<>();
    /**
     * Source of truth: position (long) -> decimal concentration, result of the last update.
     * Never saved: recomputed from the sources.
     */
    private Long2DoubleOpenHashMap concentrations = new Long2DoubleOpenHashMap();

    /**
     * Manager of the dimension: read from disk on the first call, or created empty.
     * Later calls return the same instance (cached by the {@code DimensionDataStorage}).
     */
    public static RadiationGasManager get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    /**
     * Declares a source at this position, or updates its strength if it already exists.
     * The cloud keeps its progress (its current reach) from one call to the next.
     * Only marks the save when something changes: a repeated call with the same strength
     * ({@link #update} calls it for every loaded source) costs nothing.
     * <p>
     * Telemetry: {@code source added} for a new source, {@code strength changed} otherwise.
     *
     * @param level    level of the manager, only used to locate the telemetry subject
     * @param strength strength of the source, 0 = does not emit
     */
    public void setSource(ServerLevel level, BlockPos pos, int strength) {
        // New source (strength 0 on creation) or different strength => needs saving
        RadiationCloud cloud = clouds.get(pos);
        boolean isNew = cloud == null;
        if (isNew) {
            cloud = new RadiationCloud(pos.immutable());
            clouds.put(cloud.getOrigin(), cloud);
        }
        int before = cloud.getStrength();
        if (!cloud.setStrength(strength)) return;
        setDirty();
        GasTelemetry.onStrengthChanged(level, pos, isNew, before, cloud.getStrength());
    }

    /**
     * Removes the source; its gas disappears from the map on the next update.
     * Telemetry: {@code source removed {reason=block_removed}}.
     *
     * @param level level of the manager, only used to locate the telemetry subject
     */
    public void removeSource(ServerLevel level, BlockPos pos) {
        RadiationCloud removed = clouds.remove(pos);
        if (removed == null) return;
        setDirty();
        GasTelemetry.onSourceRemoved(level, pos, removed.getStrength(), "block_removed");
    }

    /**
     * Gas concentration on this block, as computed during the last update.
     *
     * @return decimal concentration with no cap, 0 if the gas does not reach this block
     */
    public double getConcentration(BlockPos pos) {
        return concentrations.get(pos.asLong()); // fastutil default value: 0
    }

    /**
     * Read-only view of the sources, for telemetry (snapshot at session start).
     * Do not keep it: it follows later additions and removals.
     */
    public Collection<RadiationCloud> getSources() {
        return Collections.unmodifiableCollection(clouds.values());
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level && level.getGameTime() % UPDATE_INTERVAL == 0)
            get(level).update(level);
    }

    /**
     * Called by {@code ServerLevelMixin} on every block change of the level (players, pistons, fluids,
     * explosions, contraptions). Ignored when the blocking value does not change (crop growing,
     * furnace lit, redstone): only the stable clouds next to the block search again.
     */
    public static void onBlockStateChange(ServerLevel level, BlockPos pos, BlockState oldState, BlockState newState) {
        if (RadiationCloud.blockingOf(oldState) == RadiationCloud.blockingOf(newState)) return;
        for (RadiationCloud cloud : get(level).clouds.values()) cloud.onBlockChanged(pos);
    }

    /** A chunk was loaded: the stable clouds around it search again (their blocks were skipped while unloaded). */
    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        ChunkPos chunk = event.getChunk().getPos();
        for (RadiationCloud cloud : get(level).clouds.values()) cloud.onChunkLoaded(chunk);
    }

    /** Blocking values reloaded ({@code /reload}, datapack): every cloud searches again. */
    @SubscribeEvent
    public static void onDataMapsUpdated(DataMapsUpdatedEvent event) {
        if (event.getRegistryKey().equals(Registries.BLOCK)) RadiationCloud.invalidateAll();
    }

    /**
     * Reads the strength of each source from {@link RadiationEmitters}, advances all clouds and rebuilds
     * the concentration map.
     * Marks the manager for saving if a source was removed, or if a strength or a progress changed.
     */
    private void update(ServerLevel level) {
        // No source and the map is already empty: nothing to compute or clear
        if (clouds.isEmpty() && concentrations.isEmpty()) return;

        // Several overlapping sources: combined according to the config (max or sum).
        // Mode read once per update, not for each of the thousands of blocks.
        GasOverlapMode mode = CNConfigs.server().radiation.gasOverlapMode.get();
        Long2DoubleOpenHashMap next = new Long2DoubleOpenHashMap();
        // Modified in the loop, outside the fastForEach lambda (a lambda cannot modify a local variable)
        boolean changed = false;

        // Telemetry: timings only measured while a session records the module (no nanoTime otherwise)
        boolean recording = RadiationTelemetry.isRecording();
        long start = recording ? System.nanoTime() : 0L;

        // Explicit iterator: allows removing a source while iterating (it.remove())
        Iterator<RadiationCloud> it = clouds.values().iterator();
        while (it.hasNext()) {
            RadiationCloud cloud = it.next();
            BlockPos origin = cloud.getOrigin();
            RadiationCloud.Status before = cloud.getStatus();

            // Chunk of the source unloaded: cloud paused (nothing in the map), progress kept.
            // Prevents a neighbour that is still loaded from leaking gas out of a source that is no longer simulated.
            if (!level.isLoaded(origin)) {
                cloud.pause(); // status only, for telemetry: the progress (reach) is untouched
                GasTelemetry.onStatus(level, cloud, before);
                continue;
            }

            // Safety net: the block here no longer emits (gone without going through onRemove: external edit,
            // regenerated chunk... or not declared anymore) => ghost source, otherwise saved forever.
            BlockState state = level.getBlockState(origin);
            RadiationEmitter emitter = RadiationEmitters.get(state);
            if (emitter == null) {
                it.remove();
                changed = true;
                GasTelemetry.onSourceRemoved(level, origin, cloud.getStrength(), "block_missing");
                continue;
            }

            // Strength read on every update: it may change without a block change (reactor heat).
            // Safe while iterating: the source exists, so setSource does not add an entry to the map.
            setSource(level, origin, emitter.getStrength(level, origin, state));

            // Timed alone: cost of the search + merge of this cloud
            long cloudStart = recording ? System.nanoTime() : 0L;
            int reachBefore = cloud.getReach();
            Long2DoubleOpenHashMap cells = cloud.update(level);
            // Search (or cache) alone, the rest of the cloud time is the merge into the map
            long searchNanos = recording ? System.nanoTime() - cloudStart : 0L;
            // mergeDouble: absent block => takes the value; already present => mode.combine(old, new)
            cells.long2DoubleEntrySet().fastForEach(e -> next.mergeDouble(e.getLongKey(), e.getDoubleValue(), mode::combine));
            // Progress is part of the save: rewrite it while the cloud grows or shrinks
            changed |= cloud.getReach() != reachBefore;
            if (recording) GasTelemetry.afterCloudUpdate(level, cloud, before, searchNanos, System.nanoTime() - cloudStart);
        }

        // Replace the map at once: a block no longer reached by any cloud disappears by itself
        concentrations = next;
        if (changed) setDirty();
        if (recording) GasTelemetry.afterManagerUpdate(level, clouds.size(), concentrations, System.nanoTime() - start);

        if (DEBUG_PARTICLES) spawnDebugParticles(level);
    }

    /**
     * WIP: makes the cloud visible with particles sent by the server ({@code sendParticles},
     * received by players within 32 blocks). Density follows the displayed concentration.
     * Replaced by task 6 (server-to-client particles measured with telemetry, fake blocks).
     */
    private void spawnDebugParticles(ServerLevel level) {
        RandomSource random = level.getRandom();
        concentrations.long2DoubleEntrySet().fastForEach(e -> {
            int c = RadiationGasBlock.displayLevel(e.getDoubleValue());
            // Same density as RadiationGasBlock.animateTick: 1 chance in 2 at 15, 1 in 16 at 1
            if (c < 1 || random.nextInt(RadiationGasBlock.MAX_CONCENTRATION + 2 - c) != 0) return;
            BlockPos pos = BlockPos.of(e.getLongKey());
            // 1 particle at the centre of the block, random spread of ±0.3 on each axis, speed 0
            level.sendParticles(RadiationGasBlock.DEBUG_PARTICLE,
                    pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                    1, 0.3, 0.3, 0.3, 0);
        });
    }

    /**
     * Reads the file: recreates the sources. Clouds are recomputed on the next update
     * (less than a second), at their saved progress: no regrowth from zero.
     */
    private static RadiationGasManager load(CompoundTag tag, HolderLookup.Provider registries) {
        RadiationGasManager manager = new RadiationGasManager();
        ListTag list = tag.getList(TAG_SOURCES, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            RadiationCloud cloud = RadiationCloud.load(list.getCompound(i));
            manager.clouds.put(cloud.getOrigin(), cloud);
        }

        return manager;
    }

    /**
     * Writes the file. Called by Minecraft (autosave, server stop) only if
     * {@link #setDirty()} was called since the last save.
     */
    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        ListTag list = new ListTag();
        clouds.values().forEach(cloud -> list.add(cloud.save()));
        tag.put(TAG_SOURCES, list);

        return tag;
    }
}
