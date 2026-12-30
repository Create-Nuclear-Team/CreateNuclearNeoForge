package net.nuclearteam.createnuclear.foundation.telemetry.report;

import net.nuclearteam.createnuclear.foundation.telemetry.sink.TelemetryLineReader.Line;

import java.util.*;

import static net.nuclearteam.createnuclear.foundation.telemetry.report.ReportWriter.num;
import static net.nuclearteam.createnuclear.foundation.telemetry.report.ReportWriter.ticks;

/**
 * How long the dose takes to reach each Radiation level, in two tables that must not be mixed:
 * <ul>
 *   <li><b>rises</b>: from the start of an irradiation episode to Radiation I, then from one level to the next
 *       while the dose rises. These are the times the accumulation formula predicts, so they can be checked
 *       against it;</li>
 *   <li><b>rises after a fall</b>: the level went down, then up again within the same episode. The dose starts
 *       just below the threshold, so the time says nothing about the formula; it shows how often and how fast
 *       the level flickers around a threshold (effect, icon and particles coming and going), e.g. at the edge of
 *       a gas cloud.</li>
 * </ul>
 * Only tracked entities count (those with a label such as {@code player_1}): the events of the others are written
 * at DEBUG and may be missing from the file.
 * <p>
 * The start of an episode is not written when it begins, so it is rebuilt:
 * <ol>
 *   <li>from its end: {@code irradiation ended} (tick minus {@code ticks}) or {@code irradiated entity died}
 *       (tick minus {@code irradiation_ticks});</li>
 *   <li>else, for the first episode of an entity, from {@code tracking started}: an entity is tracked from its
 *       first dose;</li>
 *   <li>else it is unknown, and the step to the first level is left out.</li>
 * </ol>
 * A dose saved before the session started counts from the first tick the session saw it.
 */
public final class LevelTimesSection implements ReportSection {
    /** Rows of the detail table; the rest is only counted, so a long session does not flood the report. */
    static final int MAX_DETAIL_ROWS = 30;

    private static final String LEVEL_CHANGED = "radiation level changed";
    private static final String TRACKING_STARTED = "tracking started";
    private static final String IRRADIATION_ENDED = "irradiation ended";
    private static final String DIED = "irradiated entity died";
    private static final Set<String> MESSAGES = Set.of(LEVEL_CHANGED, TRACKING_STARTED, IRRADIATION_ENDED, DIED);

    /** Rate attributes of a level change, added up to give the rate at that moment. */
    private static final List<String> RATES = List.of("items", "biome", "gas", "contact", "entity_rate");

    private static final String[] ROMAN = {"0", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI"};

    /**
     * One rise of the Radiation level.
     *
     * @param session   session id
     * @param entity    label of the entity
     * @param type      entity type as written ({@code <player>} for every player)
     * @param from      display level before (0 = no effect)
     * @param to        display level after
     * @param ticks     ticks it took: since the episode start for the first level, since {@code from} was reached
     *                  for a rise, since the fall to {@code from} for a rise after a fall
     * @param start     where the episode start came from: {@code ended}, {@code death} or {@code tracking}; empty
     *                  for the other steps
     * @param afterFall {@code true} if the level had just gone down to {@code from}
     * @param dose      accumulated dose when the level changed
     * @param rate      total rate when the level changed, before resistance
     */
    record Step(String session, String entity, String type, int from, int to, double ticks, String start,
                boolean afterFall, double dose, double rate) {}

    /** Steps of one session, plus the level changes left out because they come from the old model. */
    private record SessionSteps(List<Step> steps, int oldModel) {}

    /** One irradiation episode of one entity, while it is read. */
    private static final class Episode {
        final List<Line> changes = new ArrayList<>();
        double start = Double.NaN;
        String startSource = "";
    }

    @Override
    public String title() {
        return "Time to each Radiation level";
    }

    @Override
    public void write(List<SessionLog> sessions, ReportWriter out) {
        List<Step> steps = new ArrayList<>();
        int oldModel = 0;
        for (SessionLog s : sessions) {
            SessionSteps read = steps(s);
            steps.addAll(read.steps());
            oldModel += read.oldModel();
        }

        out.paragraph("Only tracked entities are counted. A rise right after a fall is kept apart: the dose starts "
                + "just below the threshold, so its time says nothing about the formula.");
        if (oldModel > 0) {
            out.paragraph("_" + oldModel + " level change(s) without a dose were left out: they come from sessions "
                    + "recorded before the accumulation model._");
        }

        out.heading(3, "Rises");
        out.paragraph("Ticks from the start of an irradiation episode to Radiation I, then from one level to the "
                + "next while the dose rises: the times the formula predicts.");
        summary(out, steps.stream().filter(step -> !step.afterFall()).toList(), "Min", "Median", "Max");

        out.heading(3, "Rises after a fall");
        out.paragraph("The level went down, then up again within the same episode: ticks spent below the threshold "
                + "before going back up. Many short ones mean the level flickers around that threshold.");
        summary(out, steps.stream().filter(Step::afterFall).toList(), "Min below", "Median below", "Max below");

        out.heading(3, "Detail");
        List<List<String>> detail = new ArrayList<>();
        for (Step step : steps.subList(0, Math.min(steps.size(), MAX_DETAIL_ROWS))) {
            detail.add(List.of(
                    step.session(),
                    step.entity(),
                    "`" + step.type() + "`",
                    change(step.from(), step.to()) + (step.afterFall() ? " (after a fall)" : ""),
                    ticks(step.ticks()),
                    step.start().isEmpty() ? "–" : step.start(),
                    num(step.dose()),
                    num(step.rate())));
        }
        out.table(List.of("Session", "Entity", "Type", "Change", "Ticks", "Start from", "Dose", "Rate"), detail);
        if (steps.size() > MAX_DETAIL_ROWS) {
            out.paragraph("_" + (steps.size() - MAX_DETAIL_ROWS) + " more step(s) not shown._");
        }
    }

    /**
     * One row per entity type and change: count, then min, median and max of the ticks.
     *
     * @param min    title of the min column
     * @param median title of the median column
     * @param max    title of the max column
     */
    private static void summary(ReportWriter out, List<Step> steps, String min, String median, String max) {
        Map<Step, List<Double>> byChange = new TreeMap<>(Comparator.comparing(Step::type)
                .thenComparingInt(Step::from).thenComparingInt(Step::to));
        for (Step step : steps) byChange.computeIfAbsent(step, k -> new ArrayList<>()).add(step.ticks());
        List<List<String>> rows = new ArrayList<>();
        byChange.forEach((key, values) -> rows.add(List.of(
                "`" + key.type() + "`",
                change(key.from(), key.to()),
                Integer.toString(values.size()),
                ticks(Stats.min(values)),
                ticks(Stats.median(values)),
                ticks(Stats.max(values)))));
        out.table(List.of("Type", "Change", "Count", min, median, max), rows);
    }

    /** Reads the level rises of every tracked entity of a session, in file order. */
    private static SessionSteps steps(SessionLog s) {
        Map<String, List<Line>> byEntity = new LinkedHashMap<>();
        int oldModel = 0;
        for (Line l : s.lines()) {
            if (SessionLog.METRICS.equals(l.category()) || !MESSAGES.contains(l.message())) continue;
            String entity = l.text("entity");
            if (entity == null) continue;
            // The old model wrote level changes without a dose: its times do not follow the current formula
            if (LEVEL_CHANGED.equals(l.message()) && l.text("dose") == null) {
                oldModel++;
                continue;
            }
            byEntity.computeIfAbsent(entity, k -> new ArrayList<>()).add(l);
        }

        List<Step> steps = new ArrayList<>();
        byEntity.forEach((entity, lines) -> {
            double trackedAt = Double.NaN;
            boolean first = true;
            Episode episode = null;
            for (Line l : lines) {
                switch (l.message()) {
                    case TRACKING_STARTED -> trackedAt = l.tick();
                    case LEVEL_CHANGED -> {
                        if (episode == null) episode = new Episode();
                        episode.changes.add(l);
                    }
                    case IRRADIATION_ENDED, DIED -> {
                        if (episode == null) episode = new Episode();
                        boolean ended = IRRADIATION_ENDED.equals(l.message());
                        double length = l.number(ended ? "ticks" : "irradiation_ticks", Double.NaN);
                        if (!Double.isNaN(length)) {
                            episode.start = l.tick() - length;
                            episode.startSource = ended ? "ended" : "death";
                        }
                        close(s.id(), entity, episode, first, trackedAt, steps);
                        first = false;
                        episode = null;
                    }
                    default -> { }
                }
            }
            // Still irradiated when the session stopped
            if (episode != null) close(s.id(), entity, episode, first, trackedAt, steps);
        });
        return new SessionSteps(steps, oldModel);
    }

    /**
     * Turns the level changes of a finished episode into steps.
     *
     * @param first     {@code true} for the first episode of the entity in the session
     * @param trackedAt tick of {@code tracking started}, or {@code NaN}
     */
    private static void close(String session, String entity, Episode episode, boolean first, double trackedAt,
                              List<Step> out) {
        if (Double.isNaN(episode.start) && first && !Double.isNaN(trackedAt)) {
            episode.start = trackedAt;
            episode.startSource = "tracking";
        }
        Line previous = null;
        for (Line c : episode.changes) {
            int from = (int) c.number("from", -1);
            int to = (int) c.number("to", -1);
            if (to > from && from >= 0) {
                double ticks = Double.NaN;
                String start = "";
                boolean afterFall = false;
                if (previous == null) {
                    // First level of the episode: measured from its start, when known
                    if (from == 0 && !Double.isNaN(episode.start)) {
                        ticks = c.tick() - episode.start;
                        start = episode.startSource;
                    }
                } else {
                    int previousFrom = (int) previous.number("from", -1);
                    int previousTo = (int) previous.number("to", -1);
                    // Measured from the change that brought the level to "from": a rise, or a fall
                    if (previousTo == from) {
                        ticks = c.tick() - previous.tick();
                        afterFall = previousTo < previousFrom;
                    }
                }
                if (!Double.isNaN(ticks)) out.add(step(session, entity, c, from, to, ticks, start, afterFall));
            }
            previous = c;
        }
    }

    /** A step from one level change line. */
    private static Step step(String session, String entity, Line c, int from, int to, double ticks, String start,
                             boolean afterFall) {
        double rate = 0;
        for (String key : RATES) rate += c.number(key, 0);
        return new Step(session, entity, String.valueOf(c.text("type")), from, to, ticks, start, afterFall,
                c.number("dose", Double.NaN), rate);
    }

    /** {@code start → I} for the first level of an episode, {@code I → II} otherwise. */
    private static String change(int from, int to) {
        return (from == 0 ? "start" : level(from)) + " → " + level(to);
    }

    /** Display level in Roman numerals, as in game; the number itself above XI. */
    private static String level(int level) {
        return level >= 0 && level < ROMAN.length ? ROMAN[level] : Integer.toString(level);
    }
}
