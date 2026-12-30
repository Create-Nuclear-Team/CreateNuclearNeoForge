package net.nuclearteam.createnuclear.foundation.telemetry.report;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/**
 * Builds a Markdown report from the telemetry sessions of a folder, outside the game.
 * <p>
 * Each session is a subfolder holding a {@value SessionLog#FILE_NAME}; sessions are read oldest first (their ids
 * sort by date). Every section of {@link #SECTIONS} is written in turn; a section that fails is replaced by an
 * error line, so the others still show.
 * <p>
 * Only plain Java is used here and in the sections: the report runs without Minecraft on the classpath.
 * <p>
 * Options, all optional:
 * <ul>
 *   <li>{@code --dir <folder>}: folder of the sessions, default {@value #DEFAULT_DIR};</li>
 *   <li>{@code --out <file>}: report written, default {@value #DEFAULT_OUT};</li>
 *   <li>{@code --since <id prefix>}: only sessions whose id is at or after it, e.g. {@code 2026-12-29};</li>
 *   <li>{@code --session <id,id...>}: only these sessions.</li>
 * </ul>
 * An empty value is ignored, so a build tool can always pass every option.
 */
public final class TelemetryReport {
    /** Sessions written by the dev client and server, from the project folder. */
    public static final String DEFAULT_DIR = "run/debug/createnuclear/telemetry";
    /** Report written when {@code --out} is not given. */
    public static final String DEFAULT_OUT = "build/reports/telemetry/report.md";
    /** Sections of the report, in order. */
    public static final List<ReportSection> SECTIONS = List.of(
            new SessionsSection(),
            new LevelTimesSection(),
            new EpisodesSection(),
            new DamageSection(),
            new DeathsSection(),
            new ContagionSection(),
            new GasCostSection(),
            new AllMetricsSection()
    );

    /** Static methods only. */
    private TelemetryReport() {}

    /**
     * Reads the sessions, writes the report and prints where it went.
     *
     * @param args options, see the class description
     * @throws IOException if the sessions folder cannot be listed or the report cannot be written
     */
    public static void main(String[] args) throws IOException {
        Options options = Options.parse(args);
        Loaded loaded = load(options);
        Path out = options.out();
        Path parent = out.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        Files.writeString(out, render(loaded), StandardCharsets.UTF_8);
        System.out.println("Telemetry report: " + loaded.sessions().size() + " session(s) -> " + out.toAbsolutePath());
    }

    /**
     * Options of the command line.
     *
     * @param dir      folder of the sessions
     * @param out      report written
     * @param since    lowest session id kept, or {@code null} for all
     * @param sessions session ids kept, empty for all
     */
    record Options(Path dir, Path out, String since, Set<String> sessions) {
        /**
         * Reads {@code --key value} pairs.
         *
         * @throws IllegalArgumentException for an unknown option or an option without value
         */
        static Options parse(String[] args) {
            Path dir = Path.of(DEFAULT_DIR);
            Path out = Path.of(DEFAULT_OUT);
            String since = null;
            Set<String> sessions = new LinkedHashSet<>();
            for (int i = 0; i < args.length; i++) {
                String key = args[i];
                if (i + 1 >= args.length) throw new IllegalArgumentException("No value for " + key);
                String value = args[++i].trim();
                // Empty values come from build properties that were not set
                if (value.isEmpty()) continue;
                switch (key) {
                    case "--dir" -> dir = Path.of(value);
                    case "--out" -> out = Path.of(value);
                    case "--since" -> since = value;
                    case "--session" -> {
                        for (String id : value.split(",")) if (!id.isBlank()) sessions.add(id.trim());
                    }
                    default -> throw new IllegalArgumentException("Unknown option " + key
                            + " (expected --dir, --out, --since, --session)");
                }
            }
            return new Options(dir, out, since, Set.copyOf(sessions));
        }

        /** {@code true} if the session id passes {@code --since} and {@code --session}. */
        boolean keeps(String id) {
            if (since != null && id.compareTo(since) < 0) return false;
            return sessions.isEmpty() || sessions.contains(id);
        }
    }

    /**
     * Sessions read from the folder.
     *
     * @param dir        folder read
     * @param sessions   sessions read, oldest first
     * @param unreadable folders kept by the options whose file could not be read, with the reason
     */
    record Loaded(Path dir, List<SessionLog> sessions, List<String> unreadable) {}

    /**
     * Reads the sessions of {@code options.dir()} kept by the options, oldest first. A folder without
     * {@value SessionLog#FILE_NAME} is not a session and is skipped silently.
     *
     * @throws IOException if the folder cannot be listed
     */
    static Loaded load(Options options) throws IOException {
        List<SessionLog> sessions = new ArrayList<>();
        List<String> unreadable = new ArrayList<>();
        if (!Files.isDirectory(options.dir())) return new Loaded(options.dir(), sessions, unreadable);

        List<Path> folders;
        try (Stream<Path> list = Files.list(options.dir())) {
            folders = list.filter(Files::isDirectory)
                .filter(p -> Files.isRegularFile(p.resolve(SessionLog.FILE_NAME)))
                .filter(p -> options.keeps(p.getFileName().toString()))
                .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                .toList();
        }

        for (Path folder : folders) {
            try {
                sessions.add(SessionLog.read(folder));
            } catch (IOException e) {
                unreadable.add(folder.getFileName() + ": " + e.getMessage());
            }
        }

        return new Loaded(options.dir(), sessions, unreadable);
    }

    /** The whole report, title and every section. */
    static String render(Loaded loaded) {
        ReportWriter out = new ReportWriter();
        out.heading(1, "CreateNuclear telemetry report");
        out.paragraph(loaded.sessions().size() + " session(s) read from `" + loaded.dir() + "`.");
        if (!loaded.unreadable().isEmpty()) {
            out.paragraph("Sessions that could not be read:");
            out.bullets(loaded.unreadable());
        }
        if (loaded.sessions().isEmpty()) {
            out.paragraph("_No session to report._");
            return out.toString();
        }

        for (ReportSection section : SECTIONS) {
            out.heading(2, section.title());
            // Written apart first, so a section that fails halfway leaves no half table
            ReportWriter part = new ReportWriter();
            try {
                section.write(loaded.sessions(), part);
                out.paragraph(part.toString().strip());
            } catch (RuntimeException e) {
                out.paragraph("_Section failed: " + e + "_");
                e.printStackTrace();
            }
        }
        return out.toString();
    }
}
