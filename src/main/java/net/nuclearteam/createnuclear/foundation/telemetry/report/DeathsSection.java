package net.nuclearteam.createnuclear.foundation.telemetry.report;

import net.nuclearteam.createnuclear.foundation.telemetry.sink.TelemetryLineReader.Line;

import java.util.*;

import static net.nuclearteam.createnuclear.foundation.telemetry.report.ReportWriter.num;
import static net.nuclearteam.createnuclear.foundation.telemetry.report.ReportWriter.ticks;

/**
 * Deaths of irradiated entities and deaths caused by radiation.
 * <ul>
 *   <li>from the metrics, every entity: the {@code deaths} subject counts deaths per cause and entity type
 *       ({@code <cause>_<namespace>_<path>}), {@code all_players} / {@code all_mobs} the time irradiated before
 *       death ({@code death_irradiation_ticks});</li>
 *   <li>from the {@code irradiated entity died} events, only what the file holds (tracked entities at INFO, the
 *       others at DEBUG if written): level, dose and max health at death.</li>
 * </ul>
 * A cause is {@code radiation}, {@code fan_radiation} or {@code other} (an irradiated entity killed by something
 * else).
 */
public final class DeathsSection implements ReportSection {
    /** Causes written by the telemetry, longest first so {@code fan_radiation} is not read as {@code radiation}. */
    static final List<String> CAUSES = List.of("fan_radiation", "radiation", "other");

    /** One entity type and one cause. */
    record Key(String type, String cause) {}

    @Override
    public String title() {
        return "Deaths";
    }

    @Override
    public void write(List<SessionLog> sessions, ReportWriter out) {
        // Type ids seen in the events give back the ':' that the counter names replace by '_'
        Map<String, String> typeIds = new HashMap<>();
        Map<Key, List<Line>> events = new TreeMap<>(Comparator.comparing(Key::type).thenComparing(Key::cause));
        for (SessionLog s : sessions) {
            s.events("irradiated entity died").forEach(l -> {
                String type = String.valueOf(l.text("type"));
                typeIds.put(counterType(type), type);
                events.computeIfAbsent(new Key(type, String.valueOf(l.text("cause"))), k -> new ArrayList<>()).add(l);
            });
        }

        out.heading(3, "Deaths by type and cause, every entity");
        Map<Key, Double> counted = new HashMap<>();
        for (SessionLog s : sessions) {
            MetricSeries deaths = s.metrics(RADIATION, "deaths");
            for (String name : deaths.values()) {
                Key key = parse(name, typeIds);
                if (key != null) counted.merge(key, deaths.last(name).orElse(0), Double::sum);
            }
        }
        List<List<String>> rows = new ArrayList<>();
        counted.entrySet().stream()
                .sorted(Map.Entry.<Key, Double>comparingByValue().reversed())
                .forEach(e -> rows.add(List.of("`" + e.getKey().type() + "`", e.getKey().cause(), num(e.getValue()))));
        out.table(List.of("Type", "Cause", "Deaths"), rows);

        out.heading(3, "Time irradiated before death, every entity");
        List<List<String>> times = new ArrayList<>();
        for (String subject : List.of("all_players", "all_mobs")) {
            MetricSeries.Dist merged = MetricTables.merge(
                    sessions.stream().map(s -> s.metrics(RADIATION, subject)).toList(), "death_irradiation_ticks");
            if (merged.isEmpty()) continue;
            List<String> row = new ArrayList<>(List.of(subject));
            row.addAll(MetricTables.distRow("death_irradiation_ticks", merged));
            times.add(row);
        }
        List<String> headers = new ArrayList<>(List.of("Subject"));
        headers.addAll(MetricTables.DIST_HEADERS);
        out.table(headers, times);

        out.heading(3, "State at death, from the events");
        rows.clear();
        events.forEach((key, lines) -> rows.add(List.of(
                "`" + key.type() + "`",
                key.cause(),
                Integer.toString(lines.size()),
                num(Stats.median(Stats.values(lines, "level"))) + " / " + num(Stats.max(Stats.values(lines, "level"))),
                num(Stats.median(Stats.values(lines, "dose"))),
                ticks(Stats.median(Stats.values(lines, "irradiation_ticks"))),
                num(Stats.max(Stats.values(lines, "max_health"))))));
        out.table(List.of("Type", "Cause", "Events", "Level median / max", "Dose median", "Irradiated median",
                "Max health"), rows);
        out.paragraph("A death without `irradiation_ticks` is a death by radiation of an entity whose dose was "
                + "already back to 0, or saved before the session: it has no irradiated time.");
    }

    /**
     * Reads a counter of the {@code deaths} subject.
     *
     * @param typeIds type ids seen in the events, by their counter form
     * @return the type and cause, or {@code null} if the name starts with no known cause
     */
    static Key parse(String name, Map<String, String> typeIds) {
        for (String cause : CAUSES) {
            if (name.startsWith(cause + "_")) {
                String rest = name.substring(cause.length() + 1);
                return new Key(typeIds.getOrDefault(rest, rest), cause);
            }
        }
        return null;
    }

    /** Counter form of a type id: {@code minecraft:bat} becomes {@code minecraft_bat}. */
    private static String counterType(String type) {
        return type.replace(':', '_');
    }
}
