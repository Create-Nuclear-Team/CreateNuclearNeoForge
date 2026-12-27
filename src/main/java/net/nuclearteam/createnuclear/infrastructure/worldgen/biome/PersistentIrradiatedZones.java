package net.nuclearteam.createnuclear.infrastructure.worldgen.biome;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.nuclearteam.createnuclear.CreateNuclear;
import net.nuclearteam.createnuclear.content.radiation.gas.GasOverlapMode;
import net.nuclearteam.createnuclear.infrastructure.config.CNConfigs;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Areas irradiated by explosions, one instance per dimension, saved with it.
 * <p>
 * Two lists: the chunks whose biome was changed and not restored since, and the zone of each explosion, which
 * gives the radiation rate. A zone only acts on the chunks of the first list.
 */
public class PersistentIrradiatedZones extends SavedData {
    private static final String DATA = String.join("_", CreateNuclear.MOD_ID, "irradiated", "zones");

    /** Chunks whose biome was irradiated; removed when the biome is restored. */
    private final Set<ChunkPos> chunks = new HashSet<>();
    /** One zone per explosion. Empty in a world whose explosions are older than the zones. */
    private final List<IrradiatedZone> zones = new ArrayList<>();

    public static PersistentIrradiatedZones get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(factory(), DATA);
    }

    private static SavedData.Factory<PersistentIrradiatedZones> factory() {
        return new SavedData.Factory<>(PersistentIrradiatedZones::new, PersistentIrradiatedZones::load, DataFixTypes.LEVEL);
    }

    public void addChunks(Iterable<ChunkPos> newChunks) {
        boolean changed = false;
        for (ChunkPos pos : newChunks) {
            changed |= chunks.add(pos);
        }

        if (changed) setDirty();
    }

    public boolean containsChunk(ChunkPos pos) {
        return chunks.contains(pos);
    }

    public void removeChunk(ChunkPos pos) {
        if (chunks.remove(pos)) setDirty();
    }

    /** Adds the zone of an explosion. It only acts on the chunks still irradiated (see {@link #getRate}). */
    public void addZone(IrradiatedZone zone) {
        zones.add(zone);
        setDirty();
    }

    /**
     * Radiation rate of the explosion zones at this position, combined like the gas ({@code gas_overlap_mode}:
     * max or sum).
     *
     * @return 0 outside every zone, or in a chunk whose biome was restored
     */
    public double getRate(BlockPos pos) {
        if (zones.isEmpty() || !chunks.contains(new ChunkPos(pos))) return 0;
        GasOverlapMode mode = CNConfigs.server().radiation.gasOverlapMode.get();
        double rate = 0;
        for (IrradiatedZone zone : zones) rate = mode.combine(rate, zone.rateAt(pos));
        return rate;
    }

    /**
     * Zones that act at this position, each with its own rate ({@link IrradiatedZone#rateAt}); {@link #getRate}
     * combines them. Read by the debug command ({@code /cn radiation info place}).
     *
     * @return empty outside every zone, or in a chunk whose biome was restored
     */
    public List<IrradiatedZone> zonesAt(BlockPos pos) {
        if (!chunks.contains(new ChunkPos(pos))) return List.of();
        List<IrradiatedZone> result = new ArrayList<>();
        for (IrradiatedZone zone : zones) {
            if (zone.rateAt(pos) > 0) result.add(zone);
        }
        return result;
    }

    /** @return number of saved zones in this dimension, restored ones included (they are never removed yet) */
    public int zoneCount() {
        return zones.size();
    }

    public static PersistentIrradiatedZones load(CompoundTag nbt, HolderLookup.Provider registries) {
        PersistentIrradiatedZones data = new PersistentIrradiatedZones();
        data.readFrom(nbt);

        return data;
    }

    public void readFrom(CompoundTag nbt) {
        chunks.clear();
        ListTag list = nbt.getList("chunks", Tag.TAG_COMPOUND);
        list.forEach(tag -> {
            CompoundTag e = (CompoundTag) tag;

            chunks.add(new ChunkPos(e.getInt("x"), e.getInt("z")));
        });
        zones.clear();
        ListTag zoneList = nbt.getList("zones", Tag.TAG_COMPOUND);
        zoneList.forEach(tag -> zones.add(IrradiatedZone.load((CompoundTag) tag)));
    }

    @Override
    public @NotNull CompoundTag save(CompoundTag nbt, HolderLookup.@NotNull Provider registries) {
        ListTag list = new ListTag();
        chunks.forEach(pos -> {
            CompoundTag e = new CompoundTag();
            e.putInt("x", pos.x);
            e.putInt("z", pos.z);
            list.add(e);
        });
        nbt.put("chunks", list);

        ListTag zoneList = new ListTag();
        zones.forEach(zone -> zoneList.add(zone.save()));
        nbt.put("zones", zoneList);

        return nbt;
    }
}
