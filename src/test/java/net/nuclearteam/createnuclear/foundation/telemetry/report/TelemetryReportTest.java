package net.nuclearteam.createnuclear.foundation.telemetry.report;

import net.nuclearteam.createnuclear.foundation.telemetry.report.TelemetryReport.Options;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests of {@link TelemetryReport}: options, reading of a sessions folder, and the whole report built from
 * fake sessions written in a temporary folder, with every section.
 * <p>
 * The sessions hold metrics that no section knows ({@code spread_ms} on a gas source, a {@code reactor} module):
 * they must still show, so a metric added later to the telemetry is never lost from the report. One session was
 * started by the automated test batch ({@code scenario=} in {@code session started}), the other by hand.
 * <p>
 * Plain JUnit, without starting the game. Run with {@code ./gradlew test}.
 */
class TelemetryReportTest {
    private static final String OLD = "2026-12-28_10-00-00";
    private static final String NEW = "2026-12-29_10-00-00";
    private static final String SOURCE = "gas_source@minecraft:overworld[1,2,3]";
    private static final String SCENARIO = "deaths_level_3";

    @TempDir
    Path dir;

    /** Writes a session folder: the header of the {@code text} sink, then the lines. */
    private void session(String id, String... lines) throws IOException {
        Path folder = Files.createDirectories(dir.resolve(id));
        List<String> all = new ArrayList<>();
        all.add("# CreateNuclear telemetry, format 1, session " + id + ", started 2026-12-28T10:00:00Z, duration 400 ticks, "
                + "modules [radiation, environment, reactor], launcher dev");
        all.addAll(List.of(lines));
        Files.write(folder.resolve(SessionLog.FILE_NAME), all, StandardCharsets.UTF_8);
    }

    /** Two sessions and a folder that is not one. */
    private void sessions() throws IOException {
        // Started by hand: session started without a scenario
        session(OLD,
                "[+0][INFO][telemetry/session][server] session started {session=" + OLD + ", duration_s=20, "
                        + "modules=radiation+environment+reactor, sinks=text, launcher=console}",
                "[+0][INFO][telemetry/session][server] config {all_default=true}",
                "[+200][INFO][environment/metrics][server] metrics {mspt=12.5, players=1}",
                "[+200][INFO][radiation/metrics][" + SOURCE + "] metrics {update_ms_count=10, update_ms_p50=0.5, "
                        + "update_ms_p95=1.2, update_ms_p99=1.5, update_ms_max=2.0, spread_ms_count=10, spread_ms_p50=0.1, "
                        + "spread_ms_p95=0.2, spread_ms_p99=0.3, spread_ms_max=0.4, updates_searched=8, updates_cached=2, "
                        + "invalidated_block=1, strength=5.0, reach=12.0, cells=300, range=16.0}",
                "[+200][INFO][radiation/metrics][gas@minecraft:overworld] metrics {update_ms_count=10, update_ms_p50=0.6, "
                        + "update_ms_p95=1.3, update_ms_p99=1.6, update_ms_max=2.1, sources=1, cells=300, max_concentration=5.0}",
                "[+200][INFO][reactor/metrics][reactor@minecraft:overworld[0,64,0]] metrics {heat=250.0}",
                "[+400][INFO][telemetry/session][server] session stopped {reason=command, duration_ticks=400}");
        // Recorded before the cache of stable clouds: no cache counter. Started by the automated test batch
        session(NEW,
                "[+0][INFO][telemetry/session][server] session started {session=" + NEW + ", duration_s=10, "
                        + "modules=radiation, sinks=text, launcher=console, scenario=" + SCENARIO + "}",
                "[+200][INFO][radiation/metrics][" + SOURCE + "] metrics {update_ms_count=5, update_ms_p50=0.7, "
                        + "update_ms_p95=0.9, update_ms_p99=0.9, update_ms_max=1.0}",
                "[+200][INFO][telemetry/session][server] session stopped {reason=command, duration_ticks=200}");
        Files.createDirectories(dir.resolve("not_a_session"));
    }

    /** Options for the temporary folder, filtered by {@code --since} and {@code --session}. */
    private Options options(String since, String... ids) {
        return new Options(dir, dir.resolve("report.md"), since, Set.of(ids));
    }

    /** The text between a heading and the next heading of the same or a higher level. */
    private static String part(String report, String heading) {
        int start = report.indexOf(heading);
        assertTrue(start >= 0, "missing " + heading);
        String prefix = heading.substring(0, heading.indexOf(' ') + 1);
        int end = report.indexOf("\n" + prefix, start + heading.length());
        return report.substring(start, end < 0 ? report.length() : end);
    }

    @Test
    void emptyValuesKeepTheDefaults() {
        Options o = Options.parse(new String[] {"--dir", "", "--out", " ", "--since", "", "--session", ""});
        assertEquals(Path.of(TelemetryReport.DEFAULT_DIR), o.dir());
        assertEquals(Path.of(TelemetryReport.DEFAULT_OUT), o.out());
        assertNull(o.since());
        assertTrue(o.sessions().isEmpty());
    }

    @Test
    void readsEveryOption() {
        Options o = Options.parse(new String[] {"--dir", "a", "--out", "b.md", "--since", "2026-12-29", "--session", "x, y,"});
        assertEquals(Path.of("a"), o.dir());
        assertEquals(Path.of("b.md"), o.out());
        assertEquals("2026-12-29", o.since());
        assertEquals(Set.of("x", "y"), o.sessions());
    }

    @Test
    void badOptions() {
        assertThrows(IllegalArgumentException.class, () -> Options.parse(new String[] {"--nope", "x"}));
        assertThrows(IllegalArgumentException.class, () -> Options.parse(new String[] {"--dir"}));
    }

    @Test
    void sessionsOldestFirstAndFiltered() throws IOException {
        sessions();
        assertEquals(List.of(OLD, NEW), ids(TelemetryReport.load(options(null))));
        assertEquals(List.of(NEW), ids(TelemetryReport.load(options("2026-12-29"))));
        assertEquals(List.of(OLD), ids(TelemetryReport.load(options(null, OLD))));
        assertEquals(List.of(), ids(TelemetryReport.load(options("2026-12-29", OLD))));
    }

    /** Ids of the sessions read, in order; fails if a session could not be read. */
    private static List<String> ids(TelemetryReport.Loaded loaded) {
        assertTrue(loaded.unreadable().isEmpty(), "unreadable: " + loaded.unreadable());
        return loaded.sessions().stream().map(SessionLog::id).toList();
    }

    @Test
    void missingFolderGivesAnEmptyReport() throws IOException {
        TelemetryReport.Loaded loaded = TelemetryReport.load(new Options(dir.resolve("missing"), dir.resolve("r.md"), null, Set.of()));
        assertTrue(loaded.sessions().isEmpty());
        assertTrue(TelemetryReport.render(loaded).contains("_No session to report._"));
    }

    @Test
    void everySectionIsWritten() throws IOException {
        sessions();
        String report = TelemetryReport.render(TelemetryReport.load(options(null)));
        for (ReportSection section : TelemetryReport.SECTIONS) {
            assertTrue(report.contains("\n## " + section.title() + "\n"), "missing section " + section.title());
        }
        assertFalse(report.contains("Section failed"), report);
    }

    /** The scenario of the test batch is shown next to the session id; a session started by hand shows {@code manual}. */
    @Test
    void scenarioColumnTellsTestSessionsApart() throws IOException {
        sessions();
        String table = part(TelemetryReport.render(TelemetryReport.load(options(null))), "## Sessions");
        assertTrue(table.contains("| Session | Scenario |"), table);
        assertTrue(table.contains("| " + NEW + " | " + SCENARIO + " |"), table);
        assertTrue(table.contains("| " + OLD + " | " + SessionsSection.MANUAL + " |"), table);
    }

    @Test
    void unknownGasMetricShowsInOtherGasMetrics() throws IOException {
        sessions();
        String report = TelemetryReport.render(TelemetryReport.load(options(null)));
        assertTrue(part(report, "### Other gas metrics").contains("spread_ms"), report);
        // Shown in its own table, not repeated with the other metrics
        assertFalse(part(report, "### Other gas metrics").contains("updates_cached"), report);
    }

    @Test
    void cacheTableTellsOldSessionsApart() throws IOException {
        sessions();
        String cache = part(TelemetryReport.render(TelemetryReport.load(options(null))), "### Cache of stable clouds");
        assertTrue(cache.contains("| " + OLD + " | 8 | 2 (20 %) | 1 |"), cache);
        assertTrue(cache.contains("| " + NEW + " | – | – | – |"), cache);
    }

    @Test
    void unknownModuleShowsInTheAppendix() throws IOException {
        sessions();
        String appendix = part(TelemetryReport.render(TelemetryReport.load(options(null))), "## Appendix: all metrics");
        assertTrue(appendix.contains("### Module reactor"), appendix);
        assertTrue(appendix.contains("heat"), appendix);
        assertTrue(appendix.contains("### Module environment"), appendix);
    }

    @Test
    void mainWritesTheReport() throws IOException {
        sessions();
        Path out = dir.resolve("out").resolve("report.md");
        TelemetryReport.main(new String[] {"--dir", dir.toString(), "--out", out.toString(), "--since", "", "--session", ""});
        String report = Files.readString(out, StandardCharsets.UTF_8);
        assertTrue(report.startsWith("# CreateNuclear telemetry report"), report);
        assertTrue(report.contains("2 session(s)"), report);
    }
}
