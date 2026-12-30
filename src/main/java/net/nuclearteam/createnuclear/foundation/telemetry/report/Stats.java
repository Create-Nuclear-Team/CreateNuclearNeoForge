package net.nuclearteam.createnuclear.foundation.telemetry.report;

import net.nuclearteam.createnuclear.foundation.telemetry.sink.TelemetryLineReader.Line;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Small statistics over the values gathered from events (durations, doses).
 * <p>
 * With no value, {@link #min}, {@link #max} and {@link #median} give {@code NaN}, shown as {@code –} by
 * {@link ReportWriter#num(double)}; {@link #sum} gives 0.
 */
public final class Stats {
    /** Static methods only. */
    private Stats() {}

    /** Numeric values of an attribute over event lines, lines without it (or not a number) left out. */
    public static List<Double> values(Collection<Line> lines, String key) {
        List<Double> out = new ArrayList<>();
        for (Line l : lines) {
            double v = l.number(key, Double.NaN);
            if (!Double.isNaN(v)) out.add(v);
        }
        return out;
    }

    /** Smallest value, or {@code NaN} if there is none. */
    public static double min(Collection<Double> values) {
        return values.stream().mapToDouble(Double::doubleValue).min().orElse(Double.NaN);
    }

    /** Largest value, or {@code NaN} if there is none. */
    public static double max(Collection<Double> values) {
        return values.stream().mapToDouble(Double::doubleValue).max().orElse(Double.NaN);
    }

    /** Sum of the values, 0 if there is none. */
    public static double sum(Collection<Double> values) {
        return values.stream().mapToDouble(Double::doubleValue).sum();
    }

    /** Median; the mean of the two middle values for an even count; {@code NaN} if there is no value. */
    public static double median(Collection<Double> values) {
        if (values.isEmpty()) return Double.NaN;
        List<Double> sorted = values.stream().sorted().toList();
        int n = sorted.size();
        return n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2;
    }
}
