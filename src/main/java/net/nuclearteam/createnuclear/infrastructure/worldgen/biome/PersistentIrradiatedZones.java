package net.nuclearteam.createnuclear.infrastructure.worldgen.biome;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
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
 * gives the radiation rate. A zone only acts on the chunks of the first list. The walls around an entity reduce the
 * rate of each zone on its own line ({@link IrradiatedZone#exposureAt}).
 */
public class PersistentIrradiatedZones extends SavedData {
    private static final String DATA = String.join("_", CreateNuclear.MOD_ID, "irradiated", "zones");

    /** Chunks whose biome was irradiated; removed when the biome is restored. */
    private final Set<ChunkPos> chunks = new HashSet<>();
    /** One zone per explosion. Empty in a world whose explosions are older than the zones. */
    private final List<IrradiatedZone> zones = new ArrayList<>();

    /**
     * One zone acting at a position, with its rate before and after the walls.
     *
     * @param zone     the zone
     * @param exposure its rate at this position ({@link IrradiatedZone#exposureAt})
     */
    public record ZoneExposure(IrradiatedZone zone, IrradiatedZone.Exposure exposure) {}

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
     * Radiation rate of the explosion zones at this position, behind the walls, combined like the gas
     * ({@code gas_overlap_mode}: max or sum). Each zone has its own line to its centre: a wall on the side of one
     * zone does not protect from another one on the other side. Called every tick for every entity: no list
     * allocated.
     *
     * @param from where the entity is exposed, usually the centre of its bounding box
     * @return 0 outside every zone, or in a chunk whose biome was restored
     */
    public double getRate(Level level, Vec3 from) {
        if (zones.isEmpty() || !chunks.contains(new ChunkPos(BlockPos.containing(from)))) return 0;
        GasOverlapMode mode = CNConfigs.server().radiation.gasOverlapMode.get();
        // Read once per call, not once per zone
        int wallDepth = CNConfigs.server().radiation.explosionZoneWallDepth.get();
        double rate = 0;
        for (IrradiatedZone zone : zones) rate = mode.combine(rate, zone.exposureAt(level, from, wallDepth).rate());
        return rate;
    }

    /**
     * Zones that act at this position (rate without walls above 0), each with its rate before and after the walls;
     * {@link #getRate} combines their {@code rate}. A zone fully blocked by the walls is still listed. Read by the
     * debug command ({@code /cn radiation info place}).
     *
     * @param from where the entity is exposed, usually the centre of its bounding box
     * @return empty outside every zone, or in a chunk whose biome was restored
     */
    public List<ZoneExposure> exposuresAt(Level level, Vec3 from) {
        if (zones.isEmpty() || !chunks.contains(new ChunkPos(BlockPos.containing(from)))) return List.of();
        int wallDepth = CNConfigs.server().radiation.explosionZoneWallDepth.get();
        List<ZoneExposure> result = new ArrayList<>();
        for (IrradiatedZone zone : zones) {
            IrradiatedZone.Exposure exposure = zone.exposureAt(level, from, wallDepth);
            if (exposure.open() > 0) result.add(new ZoneExposure(zone, exposure));
        }

        return result;
    }

    /**
     * @return {@code true} if at least one zone acts at this position (rate without walls above 0), even if the walls
     *         block it fully: there, the biome value must not take over ({@code BiomeRadiation#getRate})
     */
    public boolean isInZone(Vec3 from) {
        if (zones.isEmpty()) return false;
        BlockPos pos = BlockPos.containing(from);
        if (!chunks.contains(new ChunkPos(pos))) return false;
        for (IrradiatedZone zone : zones) {
            if (zone.rateAt(pos) > 0) return true;
        }

        return false;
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
