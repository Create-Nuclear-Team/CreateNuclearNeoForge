package net.nuclearteam.createnuclear.foundation.telemetry.report;

import net.nuclearteam.createnuclear.foundation.telemetry.sink.TelemetryLineReader;
import net.nuclearteam.createnuclear.foundation.telemetry.sink.TelemetryLineReader.Line;
import net.nuclearteam.createnuclear.foundation.telemetry.sink.TextFileSink;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * One telemetry session read back from its {@code telemetry.log} (sink {@code text}).
 * <p>
 * A line that does not follow the layout is skipped and counted in {@link #malformed}, so one bad line does not
 * hide the rest of the session.
 *
 * @param id           session id, the name of its folder (e.g. {@code 2026-12-29_20-03-32}); ids sort by date
 * @param file         the file read
 * @param format       version of the line layout written in the header, or -1 if the header is missing
 * @param plannedTicks duration asked when the session started, in ticks, or -1 if unknown
 * @param modules      modules recorded by the session
 * @param lines        every event, in file order
 * @param truncated    {@code true} if the size limit of the sink was reached: later events are missing
 * @param malformed    number of lines skipped because they could not be read
 */
public record SessionLog(String id, Path file, int format, long plannedTicks, List<String> modules, List<Line> lines, boolean truncated, int malformed) {
    /** Name of the file read in each session folder: the one written by the {@code text} sink. */
    public static final String FILE_NAME = TextFileSink.FILE_NAME;
    /** Category and message of the periodic metric dumps (one line per subject, every 200 ticks by default). */
    public static final String METRICS = "metrics";

    private static final Pattern FORMAT = Pattern.compile("format (\\d+)");
    private static final Pattern DURATION = Pattern.compile("duration (\\d+) ticks");
    private static final Pattern MODULES = Pattern.compile("modules \\[([^\\]]*)\\]");

    /** Copies the lists so a session cannot be changed after it is read. */
    public SessionLog {
        modules = List.copyOf(modules);
        lines = List.copyOf(lines);
    }

    /**
     * Reads the session of a folder.
     *
     * @param folder session folder, holding {@value #FILE_NAME}
     * @throws IOException if the file cannot be read
     */
    public static SessionLog read(Path folder) throws IOException {
        Path file = folder.resolve(FILE_NAME);
        int format = -1;
        long planned = -1;
        List<String> modules = List.of();
        List<Line> lines = new ArrayList<>();
        boolean truncated = false;
        int malformed = 0;

        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String text;
            boolean first = true;
            while ((text = reader.readLine()) != null) {
                // Only the first line is the header; later comment lines are notes such as the truncation marker.
                if (first && text.startsWith("#")) {
                    format = (int) group(FORMAT, text, -1);
                    planned = group(DURATION, text, -1);
                    Matcher m = MODULES.matcher(text);
                    if (m.find() && !m.group(1).isBlank()) modules = Arrays.stream(m.group(1).split(",")).map(String::trim).toList();
                }
                first = false;
                if (text.startsWith("# truncated")) truncated = true;
                try {
                    Line line = TelemetryLineReader.parse(text);
                    if (line != null) lines.add(line);
                } catch (IllegalArgumentException e) {
                    malformed++;
                }
            }
        }
        return new SessionLog(folder.getFileName().toString(), file, format, planned, modules, lines, truncated, malformed);
    }

    /** First number of a pattern in the header, or {@code fallback}. */
    private static long group(Pattern pattern, String text, long fallback) {
        Matcher m = pattern.matcher(text);
        return m.find() ? Long.parseLong(m.group(1)) : fallback;
    }

    /**
     * Events with a given message, metric dumps excluded.
     *
     * @param message e.g. {@code radiation level changed}
     */
    public Stream<Line> events(String message) {
        return lines.stream().filter(l -> !METRICS.equals(l.category()) && message.equals(l.message()));
    }

    /**
     * Metric dumps grouped by subject, in order of first appearance.
     *
     * @param module only the dumps of this module, e.g. {@code radiation}
     */
    public Map<String, MetricSeries> metrics(String module) {
        Map<String, List<Line>> bySubject = new LinkedHashMap<>();
        for (Line l : lines) {
            if (METRICS.equals(l.category()) && METRICS.equals(l.message()) && module.equals(l.module())) {
                bySubject.computeIfAbsent(l.subject(), s -> new ArrayList<>()).add(l);
            }
        }
        Map<String, MetricSeries> out = new LinkedHashMap<>();
        bySubject.forEach((subject, dumps) -> out.put(subject, new MetricSeries(subject, dumps)));
        return out;
    }

    /**
     * Metric dumps of one subject.
     *
     * @return the series, empty if the subject was never dumped
     */
    public MetricSeries metrics(String module, String subject) {
        MetricSeries series = metrics(module).get(subject);
        return series != null ? series : new MetricSeries(subject, List.of());
    }

    /** The {@code session stopped} event, missing if the game stopped without closing the session. */
    public Optional<Line> stopped() {
        return events("session stopped").reduce((a, b) -> b);
    }

    /** Ticks actually recorded: from {@code session stopped}, else the tick of the last line. */
    public long recordedTicks() {
        return stopped().map(l -> (long) l.number("duration_ticks", -1)).filter(t -> t >= 0)
                .orElse(lines.isEmpty() ? 0 : lines.get(lines.size() - 1).tick());
    }
}
