package net.nuclearteam.createnuclear.content.radiation.gas;

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;

/**
 * Radioactive gas cloud emitted by a source.
 * <p>
 * The gas spreads through the air with a breadth-first search (BFS) from the source, up to a range
 * that depends on the strength. The concentration of each block only depends on its effective
 * distance to the source (straight-line distance + detour forced by walls): the closer, the higher.
 * In open air, the cloud is spherical.
 * <p>
 * The concentration is a decimal value with no cap (the "sum" mode can exceed 15);
 * it is only clamped to 1..15 for display ({@link RadiationGasBlock#displayLevel}).
 */
public class RadiationCloud {
    // Balancing values (range, falloff): see GasTuning
    private static final int EXPANSION_PER_UPDATE = 1;   // leak speed: blocks of distance gained per update (20 ticks)
    private static final int MAX_CELLS = 32768;           // safety cap: max blocks visited by the BFS (sphere of radius 15 ≈ 17,000)

    // NBT keys of a saved source (see RadiationGasManager)
    private static final String TAG_POS = "pos";
    private static final String TAG_STRENGTH = "strength";
    private static final String TAG_REACH = "reach";

    private final BlockPos origin;
    private int strength;  // 0 = does not emit; no cap (a reactor may exceed 15)
    private int reach;     // distance currently reached by the gas, grows up to getRange()

    /**
     * State of the cloud after its last update. Telemetry only: never saved, never read by the
     * gameplay (a loaded cloud starts as {@link #GROWING} and gets its real status on the first update).
     */
    public enum Status {
        /** Strength 0: no gas. */
        OFF,
        /** Reach still below the range: the leak is progressing. */
        GROWING,
        /** Reach equals the range: the cloud has its final size. */
        FULL,
        /** Walls stopped the gas before the reach: closed area. */
        ENCLOSED,
        /** The BFS hit {@link #MAX_CELLS}: the cloud is truncated (balancing or cap to review). */
        CAPPED,
        /** Chunk of the source unloaded: not simulated, progress kept (set by the manager). */
        PAUSED
    }

    // Telemetry only, not saved (see Status)
    private Status status = Status.GROWING;
    private int lastCells; // blocks with gas after the last update

    /**
     * New cloud with strength 0 (does not emit until {@link #setStrength} is called).
     *
     * @param origin position of the source, must be immutable (used as a key in the manager)
     */
    public RadiationCloud(BlockPos origin) {
        this.origin = origin;
    }

    /** Position of the source. */
    public BlockPos getOrigin() { return origin; }
    /** Current strength, 0 = does not emit. */
    public int getStrength() { return strength; }

    /**
     * @param strength new strength, clamped to 0 at least
     * @return true if the strength changed (the manager must then be saved)
     */
    public boolean setStrength(int strength) {
        int clamped = Math.max(0, strength);
        if (clamped == this.strength) return false;
        this.strength = clamped;
        return true;
    }

    /** Distance currently reached by the gas, saved so the cloud does not restart from zero on load. */
    public int getReach() { return reach; }

    /** State after the last update, for telemetry (see {@link Status}). */
    public Status getStatus() { return status; }
    /** Number of blocks with gas after the last update, for telemetry. */
    public int getLastCells() { return lastCells; }

    /** Marks the cloud as paused (chunk unloaded); called by the manager instead of {@link #update}. */
    public void pause() { status = Status.PAUSED; }

    /**
     * Range (in blocks of effective distance) of a source with this strength.
     * Static: usable without a cloud or a level (the {@code profile} command).
     */
    public static int rangeFor(int strength) {
        return (int) Math.ceil(strength * GasTuning.ACTIVE.rangePerStrength);
    }

    /** Maximum effective distance the gas can reach with the current strength. */
    public int getRange() {
        return rangeFor(strength);
    }

    /**
     * Advances the cloud by one step and recomputes its concentration.
     *
     * @return position (long) -> decimal concentration, no cap
     */
    public Long2DoubleOpenHashMap update(ServerLevel level) {
        Long2DoubleOpenHashMap result = new Long2DoubleOpenHashMap();
        int range = getRange();
        if (range <= 0) {
            // Source turned off: restart from zero, it will leak progressively again if turned back on
            reach = 0;
            status = Status.OFF;
            lastCells = 0;
            return result;
        }

        // Progressive expansion: the gas gains EXPANSION_PER_UPDATE blocks per update, without exceeding the range
        // (if the strength drops, reach is immediately brought back to the new range)
        reach = Math.min(reach + EXPANSION_PER_UPDATE, range);

        // BFS: nearest first => the area around the source is filled first.
        // distances: position (long) -> number of steps from the source (6 directions).
        // Steps are used to measure the detour forced by walls; the distance used for the range and the
        // concentration is the effective distance (see effectiveDistance): spherical cloud in open air.
        Long2IntOpenHashMap distances = new Long2IntOpenHashMap();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        // Starting points: the 6 neighbours of the source, at distance 1
        for (Direction dir : Direction.values())
            visit(level, origin.relative(dir), 1, distances, queue);

        double farthest = 0; // largest effective distance actually reached (walls included)
        while (!queue.isEmpty()) {
            BlockPos pos = queue.poll();
            int steps = distances.get(pos.asLong());
            double dist = effectiveDistance(pos, steps);
            // Steps come out in increasing order, effective distances do not: explicit max
            farthest = Math.max(farthest, dist);
            // Keep the block but do not expand beyond reach (nor beyond the safety cap).
            // This covers the whole sphere: on a "staircase" path towards a point, every intermediate
            // block is closer to the source than that point.
            if (dist >= reach || distances.size() >= MAX_CELLS) continue;
            for (Direction dir : Direction.values()) {
                visit(level, pos.relative(dir), steps + 1, distances, queue);
            }
        }

        // Status computed before reach is clamped below: "enclosed" compares with the reach aimed at
        boolean capped = distances.size() >= MAX_CELLS;
        boolean enclosed = farthest < reach;
        status = capped ? Status.CAPPED : enclosed ? Status.ENCLOSED : reach >= range ? Status.FULL : Status.GROWING;

        // Blocked by walls before reach = enclosed area. Clamp reach to it:
        // if a wall breaks later, the leak resumes progressively instead of appearing all at once.
        if (enclosed) reach = (int) Math.ceil(farthest);

        // Concentration of each reached block, based on its effective distance to the source
        distances.long2IntEntrySet().fastForEach(e -> {
            double dist = effectiveDistance(BlockPos.of(e.getLongKey()), e.getIntValue());
            double c = concentrationAt(strength, dist, range);
            if (c > 0) result.put(e.getLongKey(), c); // beyond range + 1, edgeFade < 0 => discarded
        });
        lastCells = result.size();

        return result;
    }

    /**
     * Effective distance from a block to the source: straight-line distance, plus the detour forced by walls.
     * <p>
     * The BFS (6 directions) counts steps; in open air, the shortest path is exactly the Manhattan distance,
     * the detour is 0 and only the Euclidean distance remains: the cloud is spherical.
     * Behind a wall, the steps exceed the Manhattan distance: the excess (going around) is added.
     * An approximation (not a true 3D shortest path), but without the cost of a 26-neighbour Dijkstra.
     *
     * @param steps number of BFS steps between the source and this block (always ≥ Manhattan distance)
     */
    private double effectiveDistance(BlockPos pos, int steps) {
        int dx = Math.abs(pos.getX() - origin.getX());
        int dy = Math.abs(pos.getY() - origin.getY());
        int dz = Math.abs(pos.getZ() - origin.getZ());
        double euclidean = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return euclidean + (steps - (dx + dy + dz)); // straight line + detour
    }

    /**
     * Concentration at a given distance from the source.
     * Static: usable without a cloud or a level (the {@code profile} command).
     * <ul>
     *   <li>{@code 1 / (1 + falloff × d)}: decrease with distance ({@link GasTuning#falloff});</li>
     *   <li>{@code edgeFade}: brings the concentration close to zero at the edge of the range,
     *       to avoid a sharp cut-off (strength 15: ~7.9 -> 0 without it, ~0.5 at the edge with it).</li>
     * </ul>
     * Example, strength 15 with {@link GasTuning#DEFAULT}: d=1 -> 13.3; d=5 -> 7.9; d=10 -> 3.5; d=15 -> 0.5.
     *
     * @param strength strength of the source
     * @param distance effective (decimal) distance between the block and the source
     * @param range    range of the source, see {@link #rangeFor(int)}
     * @return concentration, zero or negative beyond {@code range + 1}
     */
    public static double concentrationAt(int strength, double distance, int range) {
        double edgeFade = 1.0 - distance / (range + 1); // 1 at the source, 1/(range+1) at the edge
        return strength * edgeFade / (1.0 + GasTuning.ACTIVE.falloff * distance);
    }

    /**
     * Adds a block to the BFS if it lets the gas through and has not been visited yet.
     *
     * @param d distance (in steps) between this block and the source
     */
    private static void visit(ServerLevel level, BlockPos pos, int d, Long2IntOpenHashMap distances, ArrayDeque<BlockPos> queue) {
        long key = pos.asLong();
        if (distances.containsKey(key)) return;
        if (!level.isLoaded(pos)) return;                 // also handles the world height
        BlockState state = level.getBlockState(pos);
        // WIP (task 4): any block other than air or the gas itself = 100% resistance
        if (!state.isAir() && !(state.getBlock() instanceof RadiationGasBlock)) return;
        distances.put(key, d);
        queue.add(pos);
    }

    /**
     * Saves the source: position, strength and progress.
     * The concentration is never saved: it is recomputed from these three values.
     */
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLong(TAG_POS, origin.asLong());
        tag.putInt(TAG_STRENGTH, strength);
        tag.putInt(TAG_REACH, reach);

        return tag;
    }

    /** Recreates a saved source; its cloud is recomputed on the next update of the manager. */
    public static RadiationCloud load(CompoundTag tag) {
        // BlockPos.of returns an immutable position: usable as a key
        RadiationCloud cloud = new RadiationCloud(BlockPos.of(tag.getLong(TAG_POS)));
        cloud.setStrength(tag.getInt(TAG_STRENGTH));
        // No need to clamp to the range: update() does min(reach + 1, range)
        cloud.reach = Math.max(0, tag.getInt(TAG_REACH));

        return cloud;
    }
}
