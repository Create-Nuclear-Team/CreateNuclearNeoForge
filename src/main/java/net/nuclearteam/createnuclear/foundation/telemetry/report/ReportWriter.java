package net.nuclearteam.createnuclear.foundation.telemetry.report;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.OptionalDouble;

/**
 * Builds the Markdown text of the report, plus the number formats shared by the sections.
 * <p>
 * Every writing method returns the writer, so calls can be chained.
 */
public final class ReportWriter {
    /** Ticks per second of a server at full speed, to show durations in seconds as well. */
    private static final double TICKS_PER_SECOND = 20;
    private final StringBuilder out = new StringBuilder();

    /**
     * A heading.
     *
     * @param level 1 for the title, 2 for a section, 3 and more inside a section
     * @param text  heading text
     */
    public ReportWriter heading(int level, String text) {
        out.append("#".repeat(level)).append(' ').append(text).append("\n\n");
        return this;
    }

    /** A paragraph of text, Markdown allowed. */
    public ReportWriter paragraph(String text) {
        out.append(text).append("\n\n");
        return this;
    }

    /** A list, one bullet per item; nothing if the list is empty. */
    public ReportWriter bullets(Collection<String> items) {
        if (items.isEmpty()) return this;
        for (String item : items) out.append("- ").append(item).append('\n');
        out.append("\n");
        return this;
    }

    /**
     * A table. With no row, writes <i>Nothing recorded.</i> instead, so an empty table still shows that the
     * section looked.
     *
     * @param headers column titles
     * @param rows    cells, one list per row, as many cells as headers
     */
    public ReportWriter table(List<String> headers, List<List<String>> rows) {
        if (rows.isEmpty()) return paragraph("_Nothing recorded._");
        row(headers);
        List<String> rule = new ArrayList<>();
        for (int i = 0; i < headers.size(); i++) rule.add("---");
        row(rule);
        rows.forEach(this::row);
        out.append('\n');
        return this;
    }

    /** One table row. A {@code |} or a line break in a cell would break the table, so they are escaped. */
    private void row(List<String> cells) {
        out.append('|');
        for (String cell : cells) out.append(' ').append(cell.replace("|", "\\|").replace("\n", " ")).append(" |");
        out.append('\n');
    }

    /** The Markdown written so far. */
    @Override
    public String toString() {
        return out.toString();
    }

    // ------------------------------------------------------------------ formats

    /** A number: whole numbers without decimals, others with up to 2 decimals (4 below 0.01); {@code –} for none. */
    public static String num(double d) {
        if (Double.isNaN(d)) return "–";
        if (Double.isInfinite(d)) return d > 0 ? "inf" : "-inf";
        if (d == Math.rint(d) && Math.abs(d) < 1e15) return Long.toString((long) d);
        int scale = Math.abs(d) < 0.01 ? 4 : 2;
        return BigDecimal.valueOf(d).setScale(scale, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    /** {@link #num} of an optional value. */
    public static String num(OptionalDouble d) {
        return d.isPresent() ? num(d.getAsDouble()) : "–";
    }

    /** A share in percent: {@code 20 %}; {@code –} when {@code whole} is 0 or less. */
    public static String percent(double part, double whole) {
        return whole > 0 ? num(100 * part / whole) + " %" : "–";
    }

    /**
     * A share to put after a count: {@code " (20 %)"}; nothing when {@code whole} is 0 or less, so the count
     * stands alone.
     */
    public static String share(double part, double whole) {
        return whole > 0 ? " (" + percent(part, whole) + ")" : "";
    }

    /** A duration in ticks, with seconds: {@code 570 (28.5 s)}. */
    public static String ticks(double ticks) {
        if (Double.isNaN(ticks)) return "–";
        return num(ticks) + " (" + num(ticks / TICKS_PER_SECOND) + " s)";
    }
}
