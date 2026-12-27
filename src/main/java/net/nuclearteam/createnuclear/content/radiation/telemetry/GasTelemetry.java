package net.nuclearteam.createnuclear.content.radiation.telemetry;

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.nuclearteam.createnuclear.content.radiation.gas.GasParticles;
import net.nuclearteam.createnuclear.content.radiation.gas.RadiationCloud;
import net.nuclearteam.createnuclear.content.radiation.gas.RadiationGasManager;
import net.nuclearteam.createnuclear.foundation.telemetry.Telemetry;
import net.nuclearteam.createnuclear.foundation.telemetry.api.Subject;
import net.nuclearteam.createnuclear.foundation.telemetry.api.TelemetryLevel;
import net.nuclearteam.createnuclear.foundation.telemetry.metrics.MetricSet;

/**
 * Gas side of the {@value RadiationTelemetryModule#ID} module, called by {@link RadiationGasManager}.
 * <ul>
 *   <li>events ({@code gas} category): sources present at session start, added, changed, removed;
 *       cloud status changes ({@link RadiationCloud.Status}) at DEBUG, {@code CAPPED} at WARN;</li>
 *   <li>metrics per source ({@code gas_source@dim[x,y,z]}): {@code strength}, {@code range},
 *       {@code reach}, {@code cells}, {@code update_ms} (search + merge), {@code search_ms} (search or cache
 *       read alone), {@code updates_cached} / {@code updates_searched} (cache of stable clouds),
 *       {@code invalidated_<cause>} (cache dropped, see {@link RadiationCloud.Invalidation});</li>
 *   <li>metrics per dimension ({@code gas@dim}): {@code sources}, {@code cells},
 *       {@code max_concentration}, {@code update_ms}; particles of the invisible mode ({@link #onParticles}, every
 *       tick): {@code particle_packets}, {@code particle_bytes} (estimated), {@code particle_packets_ticks}.</li>
 * </ul>
 * Gauges are updated at every gas update (every 20 ticks) and not only when {@link Telemetry#isMetricsDue}:
 * gas updates follow the game time, metric dumps follow the session start, so the two rarely fall on the
 * same tick. Cheap: a few map writes, only while the module is recorded.
 * <p>
 * Event methods are safe to call outside a session ({@code NOOP} builder); the {@code after*} methods
 * are only called by the manager while {@link RadiationTelemetry#isRecording()}.
 */
public final class GasTelemetry {
    /** Subject type of a gas source, located at its block. */
    public static final String GAS_SOURCE = "gas_source";
    /** Subject type of the gas of a whole dimension. */
    public static final String GAS = "gas";

    private static final double NANOS_PER_MS = 1_000_000.0;

    private GasTelemetry() {}

    /**
     * Snapshot of a source that already existed when the session started (saved in the world):
     * without it, the file would show its metrics without ever saying where it comes from.
     */
    static void onSourcePresent(ServerLevel level, RadiationCloud cloud) {
        Telemetry.info(RadiationCategory.GAS)
                .atBlock(GAS_SOURCE, level, cloud.getOrigin())
                .msg("source present")
                .attr("strength", cloud.getStrength())
                .attr("range", cloud.getRange())
                .attr("reach", cloud.getReach())
                .attr("status", cloud.getStatus())
                .emit();
    }

    /**
     * A source was declared or its strength changed.
     *
     * @param isNew {@code true} for a new source ({@code source added}), else {@code strength changed}
     * @param from  previous strength (0 for a new source)
     * @param to    new strength
     */
    public static void onStrengthChanged(ServerLevel level, BlockPos pos, boolean isNew, int from, int to) {
        if (isNew) {
            Telemetry.info(RadiationCategory.GAS)
                    .atBlock(GAS_SOURCE, level, pos)
                    .msg("source added")
                    .attr("strength", to)
                    .attr("range", RadiationCloud.rangeFor(to))
                    .emit();
        } else {
            Telemetry.info(RadiationCategory.GAS)
                    .atBlock(GAS_SOURCE, level, pos)
                    .msg("strength changed")
                    .attr("from", from)
                    .attr("to", to)
                    .attr("range", RadiationCloud.rangeFor(to))
                    .emit();
        }
    }

    /**
     * A source was removed.
     *
     * @param reason {@code block_removed} (normal removal) or {@code block_missing} (block gone without
     *               going through {@code onRemove}: external edit, regenerated chunk... or not declared in
     *               {@code RadiationEmitters} anymore)
     */
    public static void onSourceRemoved(ServerLevel level, BlockPos pos, int strength, String reason) {
        Telemetry.info(RadiationCategory.GAS)
                .atBlock(GAS_SOURCE, level, pos)
                .msg("source removed")
                .attr("reason", reason)
                .attr("strength", strength)
                .emit();
    }

    /**
     * Emits {@code cloud status changed} if the status differs from {@code before} (transitions only).
     * {@code CAPPED} is a WARN: the cloud is truncated by the safety cap.
     *
     * @param before status before the update (or the pause)
     */
    public static void onStatus(ServerLevel level, RadiationCloud cloud, RadiationCloud.Status before) {
        RadiationCloud.Status now = cloud.getStatus();
        if (now == before) return;
        TelemetryLevel eventLevel = now == RadiationCloud.Status.CAPPED ? TelemetryLevel.WARN : TelemetryLevel.DEBUG;
        Telemetry.event(RadiationCategory.GAS, eventLevel)
                .atBlock(GAS_SOURCE, level, cloud.getOrigin())
                .msg("cloud status changed")
                .attr("from", before)
                .attr("to", now)
                .attr("strength", cloud.getStrength())
                .attr("reach", cloud.getReach())
                .attr("range", cloud.getRange())
                .attr("cells", cloud.getLastCells())
                .emit();
    }

    /**
     * After the update of one cloud: status transition and metrics of the source.
     *
     * @param before      status before the update
     * @param searchNanos time spent in {@link RadiationCloud#update} alone (search through the blocks, or cache read)
     * @param nanos       time spent on this cloud (search through the blocks + merge into the map)
     */
    public static void afterCloudUpdate(ServerLevel level, RadiationCloud cloud, RadiationCloud.Status before, long searchNanos, long nanos) {
        onStatus(level, cloud, before);
        MetricSet m = Telemetry.metrics(RadiationTelemetryModule.ID, Subject.atBlock(GAS_SOURCE, level, cloud.getOrigin()));
        m.observe("update_ms", nanos / NANOS_PER_MS);
        // update_ms - search_ms = merge into the map of the manager
        m.observe("search_ms", searchNanos / NANOS_PER_MS);
        m.inc(cloud.isLastFromCache() ? "updates_cached" : "updates_searched");
        RadiationCloud.Invalidation invalidation = cloud.getLastInvalidation();
        if (invalidation != null) m.inc(invalidation.metric);
        m.gauge("strength", cloud.getStrength());
        m.gauge("range", cloud.getRange());
        m.gauge("reach", cloud.getReach());
        m.gauge("cells", cloud.getLastCells());
    }

    /**
     * After the update of a whole dimension: metrics of the combined map.
     *
     * @param sources        number of sources, paused ones included
     * @param concentrations combined map after the update
     * @param nanos          time spent on the whole update
     */
    public static void afterManagerUpdate(ServerLevel level, int sources, Long2DoubleOpenHashMap concentrations, long nanos) {
        MetricSet m = Telemetry.metrics(RadiationTelemetryModule.ID, new Subject(GAS, level.dimension().location().toString(), null));
        m.observe("update_ms", nanos / NANOS_PER_MS);
        m.gauge("sources", sources);
        m.gauge("cells", concentrations.size());
        // Highest value of the map: above the single-source peak only in SUM mode (overlaps)
        double max = 0;
        for (double c : concentrations.values()) max = Math.max(max, c);
        m.gauge("max_concentration", max);
    }

    /**
     * After the particles of one tick ({@link GasParticles#tick}): network traffic of the invisible mode, on the
     * dimension subject. {@code particle_packets} and {@code particle_bytes} are counters, cumulative over the
     * session (bytes estimated with {@link GasParticles#PACKET_BYTES}): the traffic of an interval is the difference
     * between two dumps. The observation is reset after each dump and gives the spread per tick (p50, p95).
     * Not called on ticks without player in the level.
     *
     * @param packets packets sent during this tick, all players added up
     */
    public static void onParticles(ServerLevel level, int packets) {
        MetricSet m = Telemetry.metrics(RadiationTelemetryModule.ID, new Subject(GAS, level.dimension().location().toString(), null));
        m.inc("particle_packets", packets);
        m.inc("particle_bytes", (long) packets * GasParticles.PACKET_BYTES);
        m.observe("particle_packets_ticks", packets);
    }
}
