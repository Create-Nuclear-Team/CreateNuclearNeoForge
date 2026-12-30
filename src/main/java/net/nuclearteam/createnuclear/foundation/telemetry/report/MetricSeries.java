package net.nuclearteam.createnuclear.foundation.telemetry.report;

import net.nuclearteam.createnuclear.foundation.telemetry.sink.TelemetryLineReader.Line;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.OptionalDouble;
import java.util.Set;

/**
 * The metric dumps of one subject over a session, in order: one dump per window (200 ticks by default, plus a last
 * one when the session stops).
 * <p>
 * What a dump holds, by kind of metric ({@code MetricSet}):
 * <ul>
 *   <li><b>counter</b> ({@code inc}): total since the session started, so the last dump gives the session total;</li>
 *   <li><b>gauge</b> ({@code gauge}): last value set;</li>
 *   <li><b>distribution</b> ({@code observe}) {@code x}: {@code x_count}, {@code x_p50}, {@code x_p95},
 *       {@code x_p99}, {@code x_max} over the window only, then reset.</li>
 * </ul>
 * A line does not say whether a value is a counter or a gauge: both are read as {@link #last} or {@link #max}.
 * Percentiles of a whole session cannot be rebuilt from per-window percentiles: {@link Dist} gives the highest
 * window p95 and an approximate p50.
 */
public final class MetricSeries {
    /** Keys added by a distribution {@code x}: {@code x_count}, {@code x_p50}... */
    private static final List<String> DIST_SUFFIXES = List.of("_count", "_p50", "_p95", "_p99", "_max");

    private final String subject;
    private final List<Line> dumps;

    /**
     * @param subject subject of the dumps, as written
     * @param dumps   metric lines of that subject, in file order
     */
    public MetricSeries(String subject, List<Line> dumps) {
        this.subject = subject;
        this.dumps = List.copyOf(dumps);
    }

    /** Subject of the dumps, as written (e.g. {@code all_players}, {@code gas@minecraft:overworld}). */
    public String subject() {
        return subject;
    }

    /** {@code true} if the subject was never dumped. */
    public boolean isEmpty() {
        return dumps.isEmpty();
    }

    /** Names of the distributions: every {@code x} with an {@code x_count}, in order of first appearance. */
    public Set<String> distributions() {
        Set<String> out = new LinkedHashSet<>();
        for (Line d : dumps) {
            for (String key : d.attributes().keySet()) {
                if (key.endsWith("_count")) out.add(key.substring(0, key.length() - "_count".length()));
            }
        }
        return out;
    }

    /** Counters and gauges: every key that is not part of a distribution, in order of first appearance. */
    public Set<String> values() {
        Set<String> distributions = distributions();
        Set<String> out = new LinkedHashSet<>();
        for (Line d : dumps) {
            for (String key : d.attributes().keySet()) {
                if (!isDistributionKey(key, distributions)) out.add(key);
            }
        }

        return out;
    }

    /** {@code true} if the key is one of the five keys of a known distribution. */
    private static boolean isDistributionKey(String key, Set<String> distributions) {
        for (String suffix : DIST_SUFFIXES) {
            if (key.endsWith(suffix) && distributions.contains(key.substring(0, key.length() - suffix.length()))) return true;
        }
        return false;
    }

    /** Value of the last dump that has the key: the session total of a counter, the last value of a gauge. */
    public OptionalDouble last(String key) {
        for (int i = dumps.size() - 1; i >= 0; i--) {
            double v = dumps.get(i).number(key, Double.NaN);
            if (!Double.isNaN(v)) return OptionalDouble.of(v);
        }
        return OptionalDouble.empty();
    }

    /** Highest value of the key over the dumps (peak of a gauge). */
    public OptionalDouble max(String key) {
        return dumps.stream().mapToDouble(d -> d.number(key, Double.NaN)).filter(v -> !Double.isNaN(v)).max();
    }

    /** Every value of the key, one per dump that has it. */
    public List<Double> all(String key) {
        return dumps.stream().map(d -> d.number(key, Double.NaN)).filter(v -> !Double.isNaN(v)).toList();
    }

    /**
     * A distribution over the whole session.
     *
     * @param name distribution name, without suffix (e.g. {@code update_ms})
     */
    public Dist dist(String name) {
        long count = 0;
        double weightedP50 = 0;
        double p95 = Double.NaN;
        double max = Double.NaN;
        for (Line d : dumps) {
            long n = (long) d.number(name + "_count", 0);
            // A window where nothing was observed has no meaningful percentiles.
            if (n <= 0) continue;
            count += n;
            weightedP50 += n * d.number(name + "_p50", 0);
            p95 = Double.isNaN(p95) ? d.number(name + "_p95", Double.NaN) : Math.max(p95, d.number(name + "_p95", p95));
            max = Double.isNaN(max) ? d.number(name + "_max", Double.NaN) : Math.max(max, d.number(name + "_max", max));
        }
        return new Dist(count, count > 0 ? weightedP50 / count : Double.NaN, p95, max);
    }

    /**
     * A distribution over a session, merged from its windows.
     *
     * @param count values observed in the session
     * @param p50   mean of the window medians, weighted by their counts: an approximation of the median
     * @param p95   highest window p95: a window that was bad shows, even if the session as a whole was not
     * @param max   highest value observed
     */
    public record Dist(long count, double p50, double p95, double max) {
        /** No value observed. */
        public boolean isEmpty() {
            return count == 0;
        }
    }
}
