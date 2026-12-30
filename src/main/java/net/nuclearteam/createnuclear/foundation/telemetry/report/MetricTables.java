package net.nuclearteam.createnuclear.foundation.telemetry.report;

import net.nuclearteam.createnuclear.foundation.telemetry.report.MetricSeries.Dist;

import java.util.*;

import static net.nuclearteam.createnuclear.foundation.telemetry.report.ReportWriter.num;

/**
 * Generic tables of every metric of one or several subjects, whatever their names. A metric added to the
 * telemetry later appears in these tables without changing the report.
 */
public final class MetricTables {
    /** Columns of a distribution table. */
    public static final List<String> DIST_HEADERS = List.of("Distribution", "Count", "p50 (≈)", "p95 (worst window)", "Max");

    /** Static methods only. */
    private MetricTables() {}

    /**
     * Every metric of several subjects of the same kind (e.g. all the gas sources of a session), merged.
     * Counters and gauges give the number of subjects that have them, the sum and the highest of their last
     * values; distributions are merged ({@link #merge}).
     *
     * @param out    where to write
     * @param series the subjects to merge
     * @param skip   metrics already shown elsewhere, left out
     */
    public static void merged(ReportWriter out, Collection<MetricSeries> series, Set<String> skip) {
        Set<String> values = new LinkedHashSet<>();
        Set<String> distributions = new LinkedHashSet<>();
        for (MetricSeries s : series) {
            values.addAll(s.values());
            distributions.addAll(s.distributions());
        }
        values.removeAll(skip);
        distributions.removeAll(skip);

        List<List<String>> rows = new ArrayList<>();
        for (String key : values) {
            List<Double> lasts = new ArrayList<>();
            for (MetricSeries s : series) s.last(key).ifPresent(lasts::add);
            rows.add(List.of(key, Integer.toString(lasts.size()), num(Stats.sum(lasts)), num(Stats.max(lasts))));
        }
        if (!rows.isEmpty()) out.table(List.of("Counter or gauge", "Subjects", "Sum of last values", "Highest last value"), rows);

        rows = new ArrayList<>();
        for (String name : distributions) {
            rows.add(distRow(name, merge(series, name)));
        }
        if (!rows.isEmpty()) out.table(DIST_HEADERS, rows);
    }

    /**
     * Every metric of one subject.
     *
     * @param out    where to write
     * @param series the subject
     * @param skip   metrics already shown elsewhere, left out
     */
    public static void single(ReportWriter out, MetricSeries series, Set<String> skip) {
        List<List<String>> rows = new ArrayList<>();
        for (String key : series.values()) {
            if (skip.contains(key)) continue;
            rows.add(List.of(key, num(series.last(key)), num(series.max(key))));
        }
        if (!rows.isEmpty()) out.table(List.of("Counter or gauge", "Last value", "Highest value"), rows);

        rows = new ArrayList<>();
        for (String name : series.distributions()) {
            if (!skip.contains(name)) rows.add(distRow(name, series.dist(name)));
        }
        if (!rows.isEmpty()) out.table(DIST_HEADERS, rows);
    }

    /** One row of a distribution table, in the order of {@link #DIST_HEADERS}. */
    public static List<String> distRow(String name, Dist d) {
        return List.of(name, Long.toString(d.count()), num(d.p50()), num(d.p95()), num(d.max()));
    }

    /**
     * Merges distributions of several subjects or sessions the same way {@link MetricSeries#dist} merges windows.
     * Empty distributions are left out.
     */
    public static Dist merge(Collection<Dist> dists) {
        long count = 0;
        double weighted = 0;
        double p95 = Double.NaN;
        double max = Double.NaN;
        for (Dist d : dists) {
            if (d.isEmpty()) continue;
            count += d.count();
            weighted += d.count() * d.p50();
            p95 = maxKnown(p95, d.p95());
            max = maxKnown(max, d.max());
        }
        return new Dist(count, count > 0 ? weighted / count : Double.NaN, p95, max);
    }

    /**
     * One distribution of several subjects or sessions, merged ({@link #merge(Collection)}).
     *
     * @param series the subjects, or the same subject in several sessions
     * @param name   distribution name, without suffix
     */
    public static Dist merge(Collection<MetricSeries> series, String name) {
        List<Dist> dists = new ArrayList<>();
        for (MetricSeries s : series) dists.add(s.dist(name));
        return merge(dists);
    }

    /**
     * Sum over the subjects of the last value of a counter or of a session-total gauge; a subject without it
     * counts 0.
     */
    public static double total(Collection<MetricSeries> series, String key) {
        double sum = 0;
        for (MetricSeries s : series) sum += s.last(key).orElse(0);
        return sum;
    }

    /** {@link ReportWriter#num} of the last value of a counter or gauge, {@code –} if the subject never had it. */
    public static String last(MetricSeries series, String key) {
        return num(series.last(key));
    }

    /** Highest of two values where {@code NaN} means unknown; {@link Math#max} would give {@code NaN} instead. */
    private static double maxKnown(double a, double b) {
        if (Double.isNaN(a)) return b;
        if (Double.isNaN(b)) return a;
        return Math.max(a, b);
    }
}
