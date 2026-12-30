package net.nuclearteam.createnuclear.foundation.telemetry.report;

import net.nuclearteam.createnuclear.foundation.telemetry.sink.TelemetryLineReader.Line;

import java.util.*;

/**
 * Appendix: every metric of every module, whatever its name, so nothing recorded is missing from the report even
 * when no section reads it yet.
 * <p>
 * Modules are read from the metric dumps of the files, not from a fixed list: a new module shows here without a
 * change. Inside a module, subjects are grouped by type (the part before {@code @}, e.g. every
 * {@code gas_source@...} together; a subject without {@code @} such as {@code all_players} is its own group),
 * then merged over the sessions with {@link MetricTables#merged}. With one subject per session, the
 * {@code Subjects} column of the tables is the number of sessions that recorded the metric.
 */
public final class AllMetricsSection implements ReportSection {
    @Override
    public String title() {
        return "Appendix: all metrics";
    }

    @Override
    public void write(List<SessionLog> sessions, ReportWriter out) {
        Set<String> modules = modules(sessions);
        if (modules.isEmpty()) {
            out.paragraph("_No metric recorded._");
            return;
        }

        out.paragraph("Counters are session totals, gauges last values; the sum adds them over the subjects and "
                + "sessions of the group.");
        for (String module : modules) {
            out.heading(3, "Module " + module);
            Map<String, List<MetricSeries>> byType = new TreeMap<>();
            for (SessionLog s : sessions) {
                for (MetricSeries m : s.metrics(module).values()) {
                    byType.computeIfAbsent(type(m.subject()), k -> new ArrayList<>()).add(m);
                }
            }
            byType.forEach((type, series) -> {
                out.heading(4, "`" + type + "`");
                MetricTables.merged(out, series, Set.of());
            });
        }
    }

    /** Modules that dumped metrics in at least one session, sorted. */
    private static Set<String> modules(List<SessionLog> sessions) {
        Set<String> out = new TreeSet<>();
        for (SessionLog s : sessions) {
            for (Line l : s.lines()) {
                if (SessionLog.METRICS.equals(l.category()) && SessionLog.METRICS.equals(l.message())) out.add(l.module());
            }
        }
        return out;
    }

    /** Group of a subject: the part before {@code @}, or the whole subject if it has none. */
    static String type(String subject) {
        int at = subject.indexOf('@');
        return at < 0 ? subject : subject.substring(0, at);
    }
}
