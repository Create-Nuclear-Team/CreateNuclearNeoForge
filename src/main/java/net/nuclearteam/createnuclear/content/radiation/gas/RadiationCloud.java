package net.nuclearteam.createnuclear.content.radiation.gas;

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.nuclearteam.createnuclear.content.radiation.RadiationBlocking;

import javax.annotation.Nullable;
import java.util.PriorityQueue;

/**
 * Radioactive gas cloud emitted by a source.
 * <p>
 * The gas spreads from the source with a Dijkstra search, up to a range that depends on the strength.
 * Each block removes its {@link RadiationBlocking} value from the strength going through it: the search
 * keeps, for each block, the path with the lowest cumulative blocking (fewest steps on a tie), and does
 * not enter a block once nothing is left behind it. The concentration of a block depends on the
 * remaining strength and on its effective distance to the source (straight-line distance + detour of
 * that path): the closer, the higher. In open air, the cloud is spherical and the search is a plain BFS.
 * <p>
 * The concentration is a decimal value with no cap (the "sum" mode can exceed 15);
 * it is only clamped to 1..15 for display ({@link RadiationGasBlock#displayLevel}).
 */
public class RadiationCloud {
    // Balancing values (range, proximity curve): see GasTuning
    private static final int EXPANSION_PER_UPDATE = 1;   // leak speed: blocks of distance gained per update (20 ticks)
    private static final int MAX_CELLS = 32768;           // safety cap: max blocks visited by the search (sphere of radius 15 ≈ 17,000)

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
        /** The search hit {@link #MAX_CELLS}: the cloud is truncated (balancing or cap to review). */
        CAPPED,
        /** Chunk of the source unloaded: not simulated, progress kept (set by the manager). */
        PAUSED
    }

    /** Why a cached search was dropped. Telemetry only: counted per source by {@code GasTelemetry}. */
    public enum Invalidation {
        /** A visited block, or a block next to one, changed its blocking value ({@link #onBlockChanged}). */
        BLOCK("invalidated_block"),
        /** A chunk within range was loaded ({@link #onChunkLoaded}). */
        CHUNK("invalidated_chunk"),
        /** The strength of the source changed ({@link #setStrength}). */
        STRENGTH("invalidated_strength"),
        /** The blocking values were reloaded ({@link #invalidateAll}). */
        DATA_MAP("invalidated_data_map");

        /** Name of the counter, built once. */
        public final String metric;

        Invalidation(String metric) {
            this.metric = metric;
        }
    }

    // Telemetry only, not saved (see Status)
    private Status status = Status.GROWING;
    private int lastCells; // blocks with gas after the last update

    // Cache of stable clouds: result of the last search, reused while the cloud is stable (FULL or ENCLOSED).
    // Never saved: a loaded cloud always runs its first search.
    private Long2DoubleOpenHashMap cached; // null = search again on the next update
    private LongSet visited;              // blocks reached by the cached search, to detect a change that matters
    private int cachedGeneration;         // value of blockingGeneration when cached
    private boolean lastFromCache;        // last update returned the cached result, for telemetry
    private Invalidation invalidatedBy;   // first cause that dropped the cache since the last update, null = none
    private Invalidation lastInvalidation; // cause reported by the last update, for telemetry

    /** Incremented when the blocking values are reloaded: every cache built before is outdated. */
    private static int blockingGeneration;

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
     * Drops the cache when the strength changes.
     *
     * @param strength new strength, clamped to 0 at least
     * @return true if the strength changed (the manager must then be saved)
     */
    public boolean setStrength(int strength) {
        int clamped = Math.max(0, strength);
        if (clamped == this.strength) return false;
        this.strength = clamped;
        invalidate(Invalidation.STRENGTH); // new range and new remaining strength everywhere
        return true;
    }

    /** Distance currently reached by the gas, saved so the cloud does not restart from zero on load. */
    public int getReach() { return reach; }

    /** State after the last update, for telemetry (see {@link Status}). */
    public Status getStatus() { return status; }
    /** Number of blocks with gas after the last update, for telemetry. */
    public int getLastCells() { return lastCells; }

    /** @return {@code true} if the last update returned the cached result without searching */
    public boolean isLastFromCache() { return lastFromCache; }

    /**
     * @return why the cache was dropped before the last update (first cause only), {@code null} if it was not:
     *         no cache, or cache still valid
     */
    @Nullable
    public Invalidation getLastInvalidation() { return lastInvalidation; }

    /** Marks the cloud as paused (chunk unloaded); called by the manager instead of {@link #update}. */
    public void pause() { status = Status.PAUSED; }

    /**
     * A block changed in the level: drops the cache if the search reached this block, or a block next to it
     * (a wall broken or placed at the edge of the cloud). Blocks not next to the cloud cannot change the search.
     */
    public void onBlockChanged(BlockPos pos) {
        if (visited == null) return;
        long key = pos.asLong();
        if (visited.contains(key)) {
            invalidate(Invalidation.BLOCK);
            return;
        }
        for (Direction dir : Direction.values()) {
            if (visited.contains(BlockPos.offset(key, dir))) {
                invalidate(Invalidation.BLOCK);
                return;
            }
        }
    }

    /**
     * A chunk was loaded: drops the cache if the chunk is within range (the search skipped its blocks
     * while it was unloaded, see {@code level.isLoaded} in visit). Also covers the chunk of the source,
     * whose cloud was {@link Status#PAUSED}.
     */
    public void onChunkLoaded(ChunkPos chunk) {
        if (visited == null) return;
        int r = getRange() + 1;
        if (chunk.getMaxBlockX() >= origin.getX() - r && chunk.getMinBlockX() <= origin.getX() + r && chunk.getMaxBlockZ() >= origin.getZ() - r && chunk.getMinBlockZ() <= origin.getZ() + r)
            invalidate(Invalidation.CHUNK);
    }

    /**
     * Forgets the cached search: the next update searches again.
     *
     * @param cause kept for telemetry if a cache was really dropped, and only the first one before the next update
     */
    private void invalidate(Invalidation cause) {
        if (cached != null && invalidatedBy == null) invalidatedBy = cause;
        cached = null;
        visited = null;
    }

    /** Blocking values reloaded (datapack, {@code /reload}): every cloud searches again on its next update. */
    public static void invalidateAll() {
        blockingGeneration++;
    }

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
     * Advances the cloud by one step and recomputes its concentration, or returns the cached result
     * while the cloud is stable and nothing changed around it (see {@link #onBlockChanged}).
     * The returned map must not be modified: it may be the cache.
     *
     * @return position (long) -> decimal concentration, no cap
     */
    public Long2DoubleOpenHashMap update(ServerLevel level) {
        lastFromCache = false;
        // Cause of the dropped cache, reported once by the telemetry of this update.
        // A reload of the blocking values does not touch the clouds: detected here, from the generation.
        lastInvalidation = invalidatedBy;
        invalidatedBy = null;
        if (lastInvalidation == null && cached != null && cachedGeneration != blockingGeneration)
            lastInvalidation = Invalidation.DATA_MAP;
        int range = getRange();
        if (range <= 0) {
            // Source turned off: restart from zero, it will leak progressively again if turned back on
            reach = 0;
            status = Status.OFF;
            lastCells = 0;
            return new Long2DoubleOpenHashMap();
        }

        // Stable cloud whose blocks did not change: the search would give the same result
        // (reach and status stay as they were)
        if (cached != null && cachedGeneration == blockingGeneration) {
            lastFromCache = true;
            return cached;
        }

        Long2DoubleOpenHashMap result = new Long2DoubleOpenHashMap();

        // Progressive expansion: the gas gains EXPANSION_PER_UPDATE blocks per update, without exceeding the range
        // (if the strength drops, reach is immediately brought back to the new range)
        reach = Math.min(reach + EXPANSION_PER_UPDATE, range);

        // Dijkstra: lowest cumulative blocking first, then fewest steps (see Cell).
        // blocked: position (long) -> cumulative blocking of the best path (block itself included).
        // steps: position (long) -> number of steps of that path (6 directions), used to measure the detour
        // (see effectiveDistance): spherical cloud in open air, where every blocking is 0 (plain BFS order).
        Long2DoubleOpenHashMap blocked = new Long2DoubleOpenHashMap();
        Long2IntOpenHashMap steps = new Long2IntOpenHashMap();
        PriorityQueue<Cell> queue = new PriorityQueue<>();
        // Starting points: the 6 neighbours of the source, at distance 1
        for (Direction dir : Direction.values())
            visit(level, origin.relative(dir), 0, 1, blocked, steps, queue);

        double farthest = 0; // largest effective distance actually reached (walls included)
        while (!queue.isEmpty()) {
            Cell cell = queue.poll();
            // Outdated entry: a better path reached this block after it was queued
            if (cell.blocked() != blocked.get(cell.pos()) || cell.steps() != steps.get(cell.pos())) continue;
            BlockPos pos = BlockPos.of(cell.pos());
            double dist = effectiveDistance(pos, cell.steps());
            // Cells do not come out by increasing effective distance: explicit max
            farthest = Math.max(farthest, dist);
            // Keep the block but do not expand beyond reach, beyond the range of the strength left
            // (nothing would be received there), nor beyond the safety cap.
            // This covers the whole sphere: on a "staircase" path towards a point, every intermediate
            // block is closer to the source than that point.
            if (dist >= reach || dist >= remainingRange(strength - cell.blocked()) || steps.size() >= MAX_CELLS) continue;
            for (Direction dir : Direction.values()) {
                visit(level, pos.relative(dir), cell.blocked(), cell.steps() + 1, blocked, steps, queue);
            }
        }

        // Status computed before reach is clamped below: "enclosed" compares with the reach aimed at
        boolean capped = steps.size() >= MAX_CELLS;
        boolean enclosed = farthest < reach;
        status = capped ? Status.CAPPED : enclosed ? Status.ENCLOSED : reach >= range ? Status.FULL : Status.GROWING;

        // Blocked by walls before reach = enclosed area. Clamp reach to it:
        // if a wall breaks later, the leak resumes progressively instead of appearing all at once.
        if (enclosed) reach = (int) Math.ceil(farthest);

        // Concentration of each reached block, from the strength left and its effective distance to the source
        blocked.long2DoubleEntrySet().fastForEach(e -> {
            long key = e.getLongKey();
            double dist = effectiveDistance(BlockPos.of(key), steps.get(key));
            double c = concentrationBehind(strength - e.getDoubleValue(), dist);
            if (c > 0) result.put(key, c); // beyond the remaining range, proximity = 0 => discarded
        });
        lastCells = result.size();

        // Stable cloud (final size, or closed by walls): keep the result until a block changes nearby.
        // ENCLOSED is stable too: reach was clamped to the farthest block, the next search finds the same blocks.
        boolean stable = status == Status.FULL || status == Status.ENCLOSED;
        cached = stable ? result : null;
        visited = stable ? blocked.keySet() : null;
        cachedGeneration = blockingGeneration;

        return result;
    }

    /**
     * Range (in blocks of effective distance) of the strength left behind walls ({@code R'}):
     * {@code remaining × rangePerStrength}, rounded up, so a weakened source also reaches less far. Equals {@link #rangeFor(int)} when nothing was blocked.
     */
    public static double remainingRange(double remaining) {
        return Math.ceil(remaining * GasTuning.ACTIVE.rangePerStrength);
    }

    /**
     * Concentration behind walls: the strength left after the blocking acts as a weaker source,
     * with a range recomputed from it ({@link #remainingRange}). With nothing blocked, same value as
     * {@link #concentrationAt}: open air is unchanged.
     *
     * @param remaining strength of the source minus the cumulative blocking of the path
     * @param distance  effective (decimal) distance between the block and the source
     * @return concentration, 0 if nothing is left or beyond the remaining range
     */
    public static double concentrationBehind(double remaining, double distance) {
        if (remaining <= 0) return 0;
        return remaining * GasTuning.ACTIVE.proximity.at(distance, remainingRange(remaining));
    }

    /**
     * Effective distance from a block to the source: straight-line distance, plus the detour forced by walls.
     * <p>
     * The search (6 directions) counts steps; in open air, the shortest path is exactly the Manhattan distance,
     * the detour is 0 and only the Euclidean distance remains: the cloud is spherical.
     * When the kept path goes around a wall, its steps exceed the Manhattan distance: the excess is added.
     * An approximation (not a true 3D shortest path), but without the cost of a 26-neighbour search.
     *
     * @param steps number of steps of the path kept by the search (always ≥ Manhattan distance)
     */
    private double effectiveDistance(BlockPos pos, int steps) {
        int dx = Math.abs(pos.getX() - origin.getX());
        int dy = Math.abs(pos.getY() - origin.getY());
        int dz = Math.abs(pos.getZ() - origin.getZ());
        double euclidean = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return euclidean + (steps - (dx + dy + dz)); // straight line + detour
    }

    /**
     * Concentration at a given distance from the source: {@code strength × proximity(distance / range)}
     * ({@link GasTuning#proximity}, sigmoid shared by every spatial source).
     * This concentration is the gas <b>rate</b>: combined between sources ({@code max} / {@code sum}),
     * it is what an entity standing there receives (see {@link RadiationGasExposure}).
     * Static: usable without a cloud or a level (the {@code profile} command).
     * <p>
     * Example, strength 15 (range 15) with {@link GasTuning#DEFAULT}: d=1 -> 14.8; d=5 -> 10.9;
     * d=8 -> 3.6; d=15 -> 1.5; beyond 15 -> 0.
     *
     * @param strength strength of the source
     * @param distance effective (decimal) distance between the block and the source
     * @param range    range of the source, see {@link #rangeFor(int)}
     * @return concentration, 0 beyond {@code range}
     */
    public static double concentrationAt(int strength, double distance, int range) {
        return strength * GasTuning.ACTIVE.proximity.at(distance, range);
    }

    /**
     * Offers a path to a block: kept if something is left behind the block and the path is better than
     * the one already known (lower cumulative blocking, or as low with fewer steps).
     *
     * @param blockedBefore cumulative blocking of the path up to the previous block
     * @param d             distance (in steps) between this block and the source
     */
    private void visit(ServerLevel level, BlockPos pos, double blockedBefore, int d, Long2DoubleOpenHashMap blocked, Long2IntOpenHashMap steps, PriorityQueue<Cell> queue) {
        long key = pos.asLong();
        if (pos.equals(origin)) return;                   // the source itself
        if (!level.isLoaded(pos)) return;                 // also handles the world height
        double total = blockedBefore + blockingOf(level.getBlockState(pos));
        if (total >= strength) return;                    // nothing left behind this block
        if (blocked.containsKey(key)) {
            double best = blocked.get(key);
            if (total > best || (total == best && d >= steps.get(key))) return; // not a better path
        }
        blocked.put(key, total);
        steps.put(key, d);
        queue.add(new Cell(key, total, d));
    }

    /**
     * Strength removed by a block; a gas block left by the old prototype (no longer cleaned up automatically) lets the
     * gas through like air. Package-private: used by the manager.
     */
    static double blockingOf(BlockState state) {
        return state.getBlock() instanceof RadiationGasBlock ? 0 : RadiationBlocking.of(state);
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

    /**
     * Queue entry of the Dijkstra: a block and the path that reached it.
     * Ordered by cumulative blocking, then by steps (in open air: plain BFS order).
     * An entry is outdated when a better path reached the block after it was queued; it is skipped.
     */
    private record Cell(long pos, double blocked, int steps) implements Comparable<Cell> {
        @Override
        public int compareTo(Cell other) {
            int c = Double.compare(blocked, other.blocked);
            return c != 0 ? c : Integer.compare(steps, other.steps);
        }
    }
}
