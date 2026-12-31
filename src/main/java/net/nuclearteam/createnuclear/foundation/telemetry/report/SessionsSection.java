package net.nuclearteam.createnuclear.foundation.telemetry.report;

import net.nuclearteam.createnuclear.foundation.telemetry.sink.TelemetryLineReader.Line;
import net.nuclearteam.createnuclear.foundation.telemetry.sink.TextFileSink;

import static net.nuclearteam.createnuclear.foundation.telemetry.report.ReportWriter.num;
import static net.nuclearteam.createnuclear.foundation.telemetry.report.ReportWriter.ticks;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * The sessions read: scenario, how long they recorded, how they stopped, their telemetry config and the server load.
 * Read it first: a session cut short, truncated or with a non-default config changes what the other sections mean.
 * <p>
 * The scenario column tells the sessions of the automated test batch apart (one session per scenario); pass their ids
 * to {@code -PtelemetrySessions} to build a report of one scenario only.
 */
public final class SessionsSection implements ReportSection {
    /** Shown for a session started by hand ({@code /cn telemetry start}): its {@code session started} has no scenario. */
    static final String MANUAL = "manual";

    @Override
    public String title() {
        return "Sessions";
    }

    /**
     * One row per session. {@code mspt} is a gauge, so its median and max are taken over the values of the metric
     * dumps (one per window), not over every tick.
     */
    @Override
    public void write(List<SessionLog> sessions, ReportWriter out) {
        List<List<String>> rows = new ArrayList<>();
        for (SessionLog s : sessions) {
            MetricSeries server = s.metrics("environment", "server");
            List<Double> mspt = server.all("mspt");
            rows.add(List.of(
                    s.id(),
                    scenario(s),
                    ticks(s.recordedTicks()),
                    s.stopped().map(l -> l.text("reason")).orElse("**not stopped**"),
                    String.join(", ", s.modules()),
                    config(s),
                    num(server.max("players")),
                    num(Stats.median(mspt)) + " / " + num(Stats.max(mspt)),
                    notes(s)));
        }
        out.table(List.of("Session", "Scenario", "Recorded", "Stop", "Modules", "Telemetry config", "Players (max)", "mspt median / max", "Notes"), rows);
        out.paragraph("The telemetry config is the one of `createnuclear-telemetry.toml`. The server config "
                + "(`createnuclear-server.toml`, radiation values) is not recorded: note it with the session.");
    }

    /** The {@code scenario} of {@code session started}, or {@value #MANUAL} if the session has none. */
    static String scenario(SessionLog s) {
        return s.events("session started").findFirst()
                .map(l -> l.text("scenario"))
                .orElse(null) instanceof String name && !name.isBlank() ? name : MANUAL;
    }

    /** {@code default}, the changed keys of the {@code config} line, or {@code –} if the session has none. */
    private static String config(SessionLog s) {
        Line config = s.events("config").findFirst().orElse(null);
        if (config == null) return "–";
        if ("true".equals(config.text("all_default"))) return "default";
        return config.attributes().entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining(", "));
    }

    /** What may make the session's numbers incomplete or not comparable; empty if nothing. */
    private static String notes(SessionLog s) {
        List<String> notes = new ArrayList<>();
        if (s.truncated()) notes.add("**truncated** (size limit)");
        if (s.malformed() > 0) notes.add(s.malformed() + " unreadable line(s)");
        long changes = s.events("config changed").count();
        if (changes > 0) notes.add(changes + " config change(s) during the session");
        if (s.format() != TextFileSink.FORMAT_VERSION) notes.add("format " + s.format() + ", the report expects " + TextFileSink.FORMAT_VERSION);
        return notes.isEmpty() ? "" : String.join("; ", notes);
    }
}
