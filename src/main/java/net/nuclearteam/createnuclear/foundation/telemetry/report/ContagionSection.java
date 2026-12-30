package net.nuclearteam.createnuclear.foundation.telemetry.report;

import java.util.*;

import static net.nuclearteam.createnuclear.foundation.telemetry.report.ReportWriter.num;
import static net.nuclearteam.createnuclear.foundation.telemetry.report.ReportWriter.share;

/**
 * Contagion, from the metrics of the {@code contagion} subject: every entity counts, tracked or not.
 * <ul>
 *   <li>per origin (contact sources and entities): applications ({@code applied_<origin>}) and episodes started
 *       ({@code started_<origin>});</li>
 *   <li>per session, the contagion between entities: chains ({@code chained}, {@code max_generation}), how often the
 *       cap cut the gain ({@code ticks_entity_capped} over {@code ticks_entity_rate}; sessions recorded before that
 *       counter existed show no share) and rays stopped by walls ({@code entity_blocked_out});</li>
 *   <li>every other metric of the subject, merged over the sessions, so a metric added later shows without a
 *       change here.</li>
 * </ul>
 * The generations should stop growing quickly: with the cap, generation {@code n} stays below
 * {@code coefficient^n × dose of the original carrier}.
 */
public final class ContagionSection implements ReportSection {
    private static final String SUBJECT = "contagion";
    private static final String APPLIED = "applied_";
    private static final String STARTED = "started_";
    /** Counters and gauges shown in the per-session table, left out of the generic one. */
    private static final List<String> SESSION_KEYS = List.of("chained", "max_generation", "ticks_entity_rate",
            "ticks_entity_gaining", "ticks_entity_capped", "entity_blocked_out");

    @Override
    public String title() {
        return "Contagion";
    }

    @Override
    public void write(List<SessionLog> sessions, ReportWriter out) {
        List<MetricSeries> series = new ArrayList<>();
        Map<String, MetricSeries> bySession = new LinkedHashMap<>();
        for (SessionLog s : sessions) {
            MetricSeries contagion = s.metrics(RADIATION, SUBJECT);
            if (contagion.isEmpty()) continue;
            series.add(contagion);
            bySession.put(s.id(), contagion);
        }

        out.heading(3, "By origin");
        Map<String, double[]> origins = new TreeMap<>();
        Set<String> skip = new LinkedHashSet<>(SESSION_KEYS);
        for (MetricSeries s : series) {
            for (String key : s.values()) {
                int column = key.startsWith(APPLIED) ? 0 : key.startsWith(STARTED) ? 1 : -1;
                if (column < 0) continue;
                skip.add(key);
                String origin = key.substring(column == 0 ? APPLIED.length() : STARTED.length());
                origins.computeIfAbsent(origin, k -> new double[2])[column] += s.last(key).orElse(0);
            }
        }
        List<List<String>> rows = new ArrayList<>();
        origins.forEach((origin, counts) -> rows.add(List.of(origin, num(counts[0]), num(counts[1]))));
        out.table(List.of("Origin", "Applications", "Episodes started"), rows);
        out.paragraph("A contact source applies its rate every tick: compare episodes, not applications.");

        out.heading(3, "Between entities, per session");
        List<List<String>> perSession = new ArrayList<>();
        bySession.forEach((id, s) -> {
            OptionalDouble withRate = s.last("ticks_entity_rate");
            double capped = s.last("ticks_entity_capped").orElse(0);
            // Sessions recorded before ticks_entity_rate existed have no denominator: no share shown
            String share = share(capped, withRate.orElse(0));
            perSession.add(List.of(
                    id,
                    num(s.last("chained")),
                    num(s.last("max_generation")),
                    num(withRate),
                    num(s.last("ticks_entity_gaining")),
                    num(capped) + share,
                    num(s.last("entity_blocked_out"))));
        });
        out.table(List.of("Session", "Chained", "Max generation", "Ticks with entity rate", "Ticks gaining",
                "Ticks capped", "Rays blocked out"), perSession);
        out.paragraph("`Ticks capped` counts the ticks where the cap cut the entity contagion, fully or partly; its "
                + "share is taken over the ticks with an entity rate. A fully capped tick adds no dose, so it is not "
                + "in `Ticks gaining`. A growing max generation across sessions would mean the cap does not stop "
                + "the chains.");

        out.heading(3, "Other contagion metrics, all sessions");
        if (series.isEmpty()) out.paragraph("_Nothing recorded._");
        else MetricTables.merged(out, series, skip);
    }
}
