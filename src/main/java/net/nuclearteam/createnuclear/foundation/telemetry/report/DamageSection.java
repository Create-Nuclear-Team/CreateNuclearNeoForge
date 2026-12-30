package net.nuclearteam.createnuclear.foundation.telemetry.report;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static net.nuclearteam.createnuclear.foundation.telemetry.report.ReportWriter.num;
import static net.nuclearteam.createnuclear.foundation.telemetry.report.ReportWriter.share;

/**
 * Radiation damage (one hit every 10 ticks), from the metrics of {@code all_players} and {@code all_mobs}: every
 * entity counts, tracked or not.
 * <ul>
 *   <li>{@code damage_hits}, {@code damage_hits_ignored}: counters; a hit is ignored when {@code hurt} refuses it
 *       (invulnerability frames started by another source, invulnerable entity, creative player);</li>
 *   <li>{@code damage_taken}, {@code damage_avoided}: gauges holding the session total of health lost and of damage
 *       kept away by the resistance;</li>
 *   <li>{@code damage_lost}, {@code damage_reduced}: distributions per hit; {@code damage_reduced} is what was cut
 *       after the resistance (Resistance effect, frames, other mods; armor and enchantments are bypassed).</li>
 * </ul>
 */
public final class DamageSection implements ReportSection {
    /** Aggregated subjects, with the name shown in the table. */
    private static final Map<String, String> KINDS = new LinkedHashMap<>();

    static {
        KINDS.put("all_players", "players");
        KINDS.put("all_mobs", "mobs");
    }

    @Override
    public String title() {
        return "Radiation damage";
    }

    @Override
    public void write(List<SessionLog> sessions, ReportWriter out) {
        List<List<String>> rows = new ArrayList<>();
        for (Map.Entry<String, String> kind : KINDS.entrySet()) {
            List<MetricSeries> all = new ArrayList<>();
            for (SessionLog s : sessions) {
                MetricSeries series = s.metrics(RADIATION, kind.getKey());
                if (!hasDamage(series)) continue;
                all.add(series);
                rows.add(row(s.id(), kind.getValue(), List.of(series)));
            }
            // A total only adds something when several sessions have damage
            if (all.size() > 1) rows.add(row("**all sessions**", kind.getValue(), all));
        }
        out.table(List.of("Session", "Kind", "Hits", "Ignored", "Health lost", "Avoided by resistance",
                "Lost per hit p50 (≈) / max", "Reduced after resistance: hits, p50 (≈) / max"), rows);
        out.paragraph("Before 29/12/2026 the armor still reduced radiation damage: `damage_reduced` of older sessions "
                + "includes it, newer ones only count the Resistance effect, the frames and other mods.");
    }

    /** {@code true} if the subject recorded at least one radiation hit. */
    private static boolean hasDamage(MetricSeries series) {
        return series.last("damage_hits").orElse(0) > 0;
    }

    /**
     * One row: counters and gauges added up over the series, distributions merged.
     *
     * @param series the same subject in one or several sessions
     */
    private static List<String> row(String session, String kind, List<MetricSeries> series) {
        double hits = MetricTables.total(series, "damage_hits");
        double ignored = MetricTables.total(series, "damage_hits_ignored");
        MetricSeries.Dist lost = MetricTables.merge(series, "damage_lost");
        MetricSeries.Dist reduced = MetricTables.merge(series, "damage_reduced");
        return List.of(
                session,
                kind,
                num(hits),
                num(ignored) + share(ignored, hits),
                num(MetricTables.total(series, "damage_taken")),
                num(MetricTables.total(series, "damage_avoided")),
                num(lost.p50()) + " / " + num(lost.max()),
                reduced.count() + ", " + num(reduced.p50()) + " / " + num(reduced.max()));
    }
}
