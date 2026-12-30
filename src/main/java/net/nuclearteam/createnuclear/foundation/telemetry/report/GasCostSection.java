package net.nuclearteam.createnuclear.foundation.telemetry.report;

import java.util.*;
import static net.nuclearteam.createnuclear.foundation.telemetry.report.ReportWriter.num;
import static net.nuclearteam.createnuclear.foundation.telemetry.report.ReportWriter.percent;
import static net.nuclearteam.createnuclear.foundation.telemetry.report.ReportWriter.share;

/**
 * Cost of the radiation gas, from the metric dumps of the {@code radiation} module:
 * <ul>
 *   <li>per session, the update times of the sources ({@link #HIGHLIGHTED}), all sources merged, to compare
 *       sessions before and after a change of the gas code;</li>
 *   <li>per session, the cache of stable clouds: updates searched or read from the cache, and why the cache was
 *       dropped ({@code invalidated_<cause>}, causes read from the file);</li>
 *   <li>per session and dimension ({@code gas@dim}): size of the combined map and particle traffic;</li>
 *   <li>the most expensive sources ({@code gas_source@dim[x,y,z]}), at most {@value #MAX_SOURCE_ROWS};</li>
 *   <li>every other gas metric, merged over the sessions, so a metric added later shows without a change here.</li>
 * </ul>
 */
public final class GasCostSection implements ReportSection {
    /** Subject prefix of a gas source, located at its block. */
    private static final String SOURCE = "gas_source@";
    /** Subject prefix of the gas of a whole dimension. */
    private static final String DIMENSION = "gas@";
    private static final String CACHED = "updates_cached";
    private static final String SEARCHED = "updates_searched";
    private static final String INVALIDATED = "invalidated_";
    /**
     * Distributions of the sources compared session by session. A new timing of the sources is added here to show
     * in the comparison table; until then it shows in the other metrics.
     */
    static final List<String> HIGHLIGHTED = List.of("update_ms", "search_ms");
    /** Most expensive sources listed; the others are only counted. */
    static final int MAX_SOURCE_ROWS = 30;
    /** Source metrics shown in the source table. */
    private static final List<String> SOURCE_KEYS = List.of("strength", "reach", "cells");
    /** Dimension metrics shown in the dimension table. */
    private static final List<String> DIMENSION_KEYS = List.of("sources", "cells", "max_concentration", "update_ms",
            "particle_packets", "particle_bytes");

    @Override
    public String title() {
        return "Gas cost";
    }

    @Override
    public void write(List<SessionLog> sessions, ReportWriter out) {
        Map<String, List<MetricSeries>> sources = new LinkedHashMap<>();
        Map<String, List<MetricSeries>> dimensions = new LinkedHashMap<>();
        for (SessionLog s : sessions) {
            for (MetricSeries m : s.metrics(RADIATION).values()) {
                if (m.subject().startsWith(SOURCE)) sources.computeIfAbsent(s.id(), k -> new ArrayList<>()).add(m);
                else if (m.subject().startsWith(DIMENSION)) dimensions.computeIfAbsent(s.id(), k -> new ArrayList<>()).add(m);
            }
        }
        if (sources.isEmpty() && dimensions.isEmpty()) {
            out.paragraph("_No gas recorded._");
            return;
        }

        Set<String> causes = new TreeSet<>();
        for (List<MetricSeries> list : sources.values()) {
            for (MetricSeries m : list) {
                for (String key : m.values()) if (key.startsWith(INVALIDATED)) causes.add(key);
            }
        }

        writeComparison(out, sources);
        writeCache(out, sources, causes);
        writeDimensions(out, dimensions);
        writeSources(out, sources);

        out.heading(3, "Other gas metrics, all sessions");
        Set<String> sourceSkip = new HashSet<>(HIGHLIGHTED);
        sourceSkip.addAll(SOURCE_KEYS);
        sourceSkip.addAll(causes);
        sourceSkip.add(CACHED);
        sourceSkip.add(SEARCHED);
        Set<String> dimensionSkip = new HashSet<>(DIMENSION_KEYS);
        List<MetricSeries> allSources = sources.values().stream().flatMap(List::stream).toList();
        List<MetricSeries> allDimensions = dimensions.values().stream().flatMap(List::stream).toList();
        boolean any = false;
        if (hasOthers(allSources, sourceSkip)) {
            out.paragraph("Sources:");
            MetricTables.merged(out, allSources, sourceSkip);
            any = true;
        }
        if (hasOthers(allDimensions, dimensionSkip)) {
            out.paragraph("Dimensions:");
            MetricTables.merged(out, allDimensions, dimensionSkip);
            any = true;
        }
        if (!any) out.paragraph("_Nothing recorded._");
    }

    /** One row per session and highlighted distribution, all sources of the session merged. */
    private static void writeComparison(ReportWriter out, Map<String, List<MetricSeries>> sources) {
        out.heading(3, "Update time per session");
        List<String> headers = new ArrayList<>(List.of("Session", "Sources"));
        headers.addAll(MetricTables.DIST_HEADERS);
        List<List<String>> rows = new ArrayList<>();
        sources.forEach((id, list) -> {
            for (String name : HIGHLIGHTED) {
                MetricSeries.Dist merged = MetricTables.merge(list, name);
                if (merged.isEmpty()) continue;
                List<String> row = new ArrayList<>(List.of(id, Integer.toString(list.size())));
                row.addAll(MetricTables.distRow(name, merged));
                rows.add(row);
            }
        });
        out.table(headers, rows);
        out.paragraph("Milliseconds per cloud update (every 20 ticks). `update_ms` is the search plus the merge into "
                + "the map, `search_ms` the search or the cache read alone. Compare sessions with the same sources: "
                + "more or bigger clouds cost more without the code being slower.");
    }

    /** One row per session: cloud updates searched or read from the cache, and cache drops by cause. */
    private static void writeCache(ReportWriter out, Map<String, List<MetricSeries>> sources, Set<String> causes) {
        out.heading(3, "Cache of stable clouds");
        List<String> headers = new ArrayList<>(List.of("Session", "Searched", "Cached"));
        for (String cause : causes) headers.add("Dropped: " + cause.substring(INVALIDATED.length()));
        List<List<String>> rows = new ArrayList<>();
        sources.forEach((id, list) -> {
            // Sessions recorded before the cache existed have none of its counters: dashes, not zeros
            if (list.stream().noneMatch(m -> m.last(SEARCHED).isPresent() || m.last(CACHED).isPresent())) {
                List<String> row = new ArrayList<>(List.of(id, "–", "–"));
                for (String cause : causes) row.add("–");
                rows.add(row);
                return;
            }
            double searched = MetricTables.total(list, SEARCHED);
            double cached = MetricTables.total(list, CACHED);
            List<String> row = new ArrayList<>(List.of(id, num(searched), num(cached) + share(cached, searched + cached)));
            for (String cause : causes) row.add(num(MetricTables.total(list, cause)));
            rows.add(row);
        });
        out.table(headers, rows);
        out.paragraph("A stable cloud is read from the cache instead of searched again; a block change, a chunk load, "
                + "a strength change or a data map reload drops the cache of the clouds it touches.");
    }

    /** One row per session and dimension: size of the combined map and particle traffic. */
    private static void writeDimensions(ReportWriter out, Map<String, List<MetricSeries>> dimensions) {
        out.heading(3, "Per dimension");
        List<List<String>> rows = new ArrayList<>();
        dimensions.forEach((id, list) -> {
            for (MetricSeries m : list) {
                MetricSeries.Dist update = m.dist("update_ms");
                rows.add(List.of(
                        id,
                        m.subject().substring(DIMENSION.length()),
                        num(m.max("sources")),
                        num(m.max("cells")),
                        num(m.max("max_concentration")),
                        Long.toString(update.count()),
                        num(update.p50()),
                        num(update.p95()),
                        num(update.max()),
                        num(m.last("particle_packets")),
                        num(m.last("particle_bytes"))));
            }
        });
        out.table(List.of("Session", "Dimension", "Sources (max)", "Cells (max)", "Max concentration",
                "Updates", "update_ms p50 (≈)", "update_ms p95", "update_ms max", "Particle packets", "Particle bytes (≈)"), rows);
        out.paragraph("`update_ms` here is the whole update of the dimension, all sources. Particle traffic is the "
                + "session total of the invisible mode.");
    }

    /** The most expensive sources of every session, by highest window p95 of {@code update_ms}. */
    private static void writeSources(ReportWriter out, Map<String, List<MetricSeries>> sources) {
        out.heading(3, "Most expensive sources");
        record Row(String session, MetricSeries series, MetricSeries.Dist update) {}
        List<Row> all = new ArrayList<>();
        sources.forEach((id, list) -> {
            for (MetricSeries m : list) all.add(new Row(id, m, m.dist("update_ms")));
        });
        // A source never updated has no p95: listed last
        all.sort(Comparator.comparingDouble((Row r) -> Double.isNaN(r.update().p95()) ? Double.NEGATIVE_INFINITY : r.update().p95()).reversed());

        List<List<String>> rows = new ArrayList<>();
        for (Row r : all.subList(0, Math.min(MAX_SOURCE_ROWS, all.size()))) {
            MetricSeries m = r.series();
            double searched = m.last(SEARCHED).orElse(0);
            double cached = m.last(CACHED).orElse(0);
            rows.add(List.of(
                    r.session(),
                    m.subject().substring(SOURCE.length()),
                    num(m.last("strength")),
                    num(m.last("reach")),
                    num(m.max("cells")),
                    num(r.update().p50()),
                    num(r.update().p95()),
                    num(r.update().max()),
                    percent(cached, searched + cached)));
        }
        out.table(List.of("Session", "Source", "Strength", "Reach", "Cells (max)", "update_ms p50 (≈)",
                "update_ms p95", "update_ms max", "Cached"), rows);
        if (all.size() > MAX_SOURCE_ROWS) out.paragraph((all.size() - MAX_SOURCE_ROWS) + " cheaper sources not shown.");
    }

    /** {@code true} if one of the subjects has a metric that is not in {@code skip}. */
    private static boolean hasOthers(Collection<MetricSeries> series, Set<String> skip) {
        for (MetricSeries s : series) {
            for (String key : s.values()) if (!skip.contains(key)) return true;
            for (String key : s.distributions()) if (!skip.contains(key)) return true;
        }
        return false;
    }
}
