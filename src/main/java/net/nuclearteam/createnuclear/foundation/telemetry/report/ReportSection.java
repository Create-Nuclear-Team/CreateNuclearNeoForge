package net.nuclearteam.createnuclear.foundation.telemetry.report;

import java.util.List;

/**
 * One section of the telemetry report. Sections are listed in {@link TelemetryReport#SECTIONS}: adding a section
 * means writing a class and adding it there.
 * <p>
 * A section must not fail on a session that lacks its data (older session, module not recorded): it writes
 * <i>Nothing recorded.</i> instead, as {@link ReportWriter#table} does for an empty table. An exception is caught
 * by the report and shown in place of the section.
 */
public interface ReportSection {
    /** Module id of the radiation telemetry, the one most sections read. */
    String RADIATION = "radiation";

    /** Heading of the section. */
    String title();

    /**
     * Writes the body of the section, below its heading.
     *
     * @param sessions the selected sessions, oldest first; never empty
     * @param out      where to write
     */
    void write(List<SessionLog> sessions, ReportWriter out);
}
