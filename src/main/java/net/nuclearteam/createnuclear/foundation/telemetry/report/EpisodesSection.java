package net.nuclearteam.createnuclear.foundation.telemetry.report;

import net.nuclearteam.createnuclear.foundation.telemetry.sink.TelemetryLineReader.Line;

import java.util.*;

import static net.nuclearteam.createnuclear.foundation.telemetry.report.ReportWriter.num;
import static net.nuclearteam.createnuclear.foundation.telemetry.report.ReportWriter.ticks;

/**
 * How irradiation and contagion episodes end, and the end reasons no session has shown yet.
 * <p>
 * An irradiation episode runs from the first dose to the return to 0 ({@code recovered}); it can also end by a
 * death ({@code irradiated entity died}), by the entity becoming immune, or by the entity leaving its level
 * ({@code discarded}, {@code unloaded_to_chunk}, {@code unloaded_with_player}). A contagion episode ends with
 * {@code stopped} when the entity no longer receives contagion, or for the same other reasons.
 * <p>
 * The tables built from events only hold what the file holds: tracked entities at INFO, the others at DEBUG
 * only if that level was written. The table built from the metrics counts every entity, but only normal ends.
 */
public final class EpisodesSection implements ReportSection {
    /** Every end reason of an irradiation episode, in the order shown; a death is written by its own event. */
    static final List<String> IRRADIATION_REASONS = List.of("recovered", "death", "immune", "discarded",
            "unloaded_to_chunk", "unloaded_with_player");
    /** Every end reason of a contagion episode, in the order shown. */
    static final List<String> CONTAGION_REASONS = List.of("stopped", "death", "immune", "discarded",
            "unloaded_to_chunk", "unloaded_with_player");

    /** Distributions of {@code all_players} / {@code all_mobs} about episodes that ended normally. */
    private static final List<String> RECOVERED_DISTRIBUTIONS = List.of("irradiation_ticks", "recovery_ticks", "peak_dose");

    /** Type written for every player, the {@code PrivacyFilter} hides which one. */
    private static final String PLAYER_TYPE = "<player>";

    /** Players or mobs, and how the episode ended. */
    private record Key(String kind, String reason) {}

    @Override
    public String title() {
        return "Episodes";
    }

    @Override
    public void write(List<SessionLog> sessions, ReportWriter out) {
        out.heading(3, "Irradiation episodes by end");
        Map<Key, List<Line>> irradiation = byEnd(sessions, IRRADIATION_REASONS);
        List<List<String>> rows = new ArrayList<>();
        irradiation.forEach((key, lines) -> rows.add(List.of(
                key.kind(),
                key.reason(),
                Integer.toString(lines.size()),
                ticks(Stats.median(Stats.values(lines, "ticks"))),
                ticks(Stats.max(Stats.values(lines, "ticks"))),
                num(Stats.median(Stats.values(lines, "peak_dose"))),
                num(Stats.max(Stats.values(lines, "peak_level"))))));
        out.table(List.of("Kind", "End", "Count", "Ticks median", "Ticks max", "Peak dose median", "Peak level max"), rows);
        out.paragraph("A death gives its `irradiation_ticks` and `peak_dose`, but no peak level.");

        out.heading(3, "Recovered episodes, every entity");
        List<List<String>> recovered = new ArrayList<>();
        for (String kind : List.of("all_players", "all_mobs")) {
            List<MetricSeries> series = sessions.stream().map(s -> s.metrics(RADIATION, kind)).toList();
            for (String name : RECOVERED_DISTRIBUTIONS) {
                MetricSeries.Dist merged = MetricTables.merge(series, name);
                if (merged.isEmpty()) continue;
                List<String> row = new ArrayList<>(List.of(kind));
                row.addAll(MetricTables.distRow(name, merged));
                recovered.add(row);
            }
        }
        List<String> headers = new ArrayList<>(List.of("Subject"));
        headers.addAll(MetricTables.DIST_HEADERS);
        out.table(headers, recovered);

        out.heading(3, "Contagion episodes by end");
        Map<Key, List<Line>> contagion = byEnd(sessions, CONTAGION_REASONS);
        rows.clear();
        contagion.forEach((key, lines) -> rows.add(List.of(
                key.kind(),
                key.reason(),
                Integer.toString(lines.size()),
                ticks(Stats.median(Stats.values(lines, "ticks"))),
                ticks(Stats.max(Stats.values(lines, "ticks"))),
                num(Stats.median(Stats.values(lines, "entity_dose"))),
                num(Stats.max(Stats.values(lines, "generation"))))));
        out.table(List.of("Kind", "End", "Count", "Ticks median", "Ticks max", "Contagion dose median", "Generation max"), rows);

        out.heading(3, "End reasons never seen");
        List<String> missing = new ArrayList<>();
        addMissing(missing, "irradiation", IRRADIATION_REASONS, irradiation.keySet());
        addMissing(missing, "contagion", CONTAGION_REASONS, contagion.keySet());
        if (missing.isEmpty()) out.paragraph("Every end reason was seen at least once.");
        else out.bullets(missing);
        out.paragraph("An end never seen is an end whose handling was never checked by these sessions.");
    }

    /**
     * End events of tracked and DEBUG entities, grouped by kind and reason: players first, then the reasons in the
     * given order, unknown reasons last.
     *
     * @param reasons the expected reasons; {@code death} for irradiation comes from {@code irradiated entity died}
     */
    private static Map<Key, List<Line>> byEnd(List<SessionLog> sessions, List<String> reasons) {
        boolean irradiation = reasons == IRRADIATION_REASONS;
        Map<Key, List<Line>> out = new TreeMap<>(Comparator.comparing(Key::kind, Comparator.reverseOrder())
                .thenComparingInt(k -> order(reasons, k.reason())).thenComparing(Key::reason));
        for (SessionLog s : sessions) {
            if (irradiation) {
                s.events("irradiation ended").forEach(l -> add(out, l, String.valueOf(l.text("reason"))));
                // A death closes the episode without "irradiation ended"; only deaths of irradiated entities count
                s.events("irradiated entity died")
                        .filter(l -> l.text("irradiation_ticks") != null)
                        .forEach(l -> add(out, l, "death", "irradiation_ticks"));
            } else {
                s.events("contagion ended").forEach(l -> add(out, l, String.valueOf(l.text("reason"))));
            }
        }
        return out;
    }

    /** Adds an end event under its kind and reason. */
    private static void add(Map<Key, List<Line>> out, Line l, String reason) {
        out.computeIfAbsent(new Key(kind(l), reason), k -> new ArrayList<>()).add(l);
    }

    /**
     * Adds a death, read as an end event: its {@code lengthKey} is copied to {@code ticks}, so the tables read both
     * the same way.
     */
    private static void add(Map<Key, List<Line>> out, Line l, String reason, String lengthKey) {
        Map<String, String> attributes = new LinkedHashMap<>(l.attributes());
        attributes.put("ticks", l.text(lengthKey));
        add(out, new Line(l.tick(), l.level(), l.module(), l.category(), l.subject(), l.message(), attributes), reason);
    }

    /** {@code players} or {@code mobs}, from the type written in the event. */
    private static String kind(Line l) {
        return PLAYER_TYPE.equals(l.text("type")) ? "players" : "mobs";
    }

    /** Position of a reason in the expected list; unknown reasons after the others. */
    private static int order(List<String> reasons, String reason) {
        int i = reasons.indexOf(reason);
        return i < 0 ? reasons.size() : i;
    }

    /** Adds one bullet per expected reason that no kind has shown. */
    private static void addMissing(List<String> out, String episode, List<String> reasons, Set<Key> seen) {
        Set<String> seenReasons = new LinkedHashSet<>();
        for (Key key : seen) seenReasons.add(key.reason());
        for (String reason : reasons) {
            if (!seenReasons.contains(reason)) out.add(episode + ": `" + reason + "`");
        }
    }
}
