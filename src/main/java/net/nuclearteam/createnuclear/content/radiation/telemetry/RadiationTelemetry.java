package net.nuclearteam.createnuclear.content.radiation.telemetry;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.nuclearteam.createnuclear.foundation.telemetry.EventBuilder;
import net.nuclearteam.createnuclear.foundation.telemetry.Telemetry;
import net.nuclearteam.createnuclear.foundation.telemetry.api.Subject;
import net.nuclearteam.createnuclear.foundation.telemetry.api.TelemetryLevel;
import net.nuclearteam.createnuclear.foundation.telemetry.metrics.MetricSet;

import javax.annotation.Nullable;
import java.util.*;

/**
 * Exposure side of the {@value RadiationTelemetryModule#ID} module, called by
 * {@code RadiationCapability.tickRadiation} for every irradiable entity.
 * <p>
 * Two levels of detail, recorded at the same time:
 * <ul>
 *   <li><b>aggregated</b>, always: subjects {@code all_players} and {@code all_mobs}, ticks spent at
 *       each Radiation level ({@code ticks_radiation_N}) and distribution of the gas rate;</li>
 *   <li><b>per entity</b>, for the first entities exposed in the session, up to {@code detail_limit_players}
 *       players and {@code detail_limit_mobs} mobs: an anonymous label ({@code player_1}, {@code mob_3}),
 *       its own ticks per level, its dose breakdown and its level changes at INFO. Separate limits, so a
 *       group of mobs can never take the players' slots.</li>
 *   <li><b>protected entities</b> ({@code isInvulnerable}, not {@code isAffectedByPotions}): counted in
 *       {@code ticks_invulnerable} / {@code ticks_not_affected_by_potions}, and reported once per session
 *       by {@code protected entity irradiated}, whatever the detail limits.</li>
 * </ul>
 * Privacy: a label is only valid for one session. The UUID -> label map stays in memory and is never
 * written; the entity itself is passed to the event so the {@code PrivacyFilter} reduces it to
 * {@code <player>} or its type id.
 * <p>
 * Each exposure tick is also passed to {@link ContagionTelemetry} (contagion chain and episode end).
 * <p>
 * State is reset by the module at session start and stop. Server thread only.
 */
public final class RadiationTelemetry {
    /** Aggregated counters of every player. */
    static final Subject ALL_PLAYERS = Subject.of("all_players");
    /** Aggregated counters of every mob. */
    static final Subject ALL_MOBS = Subject.of("all_mobs");

    /** Protected entities already reported this session (one event each); memory only, never written. */
    private static final Set<UUID> protectedReported = new HashSet<>();

    /** Amplifiers go up to 10 in the config, i.e. Radiation XI; higher values share the last counter. */
    private static final int MAX_LEVEL = 11;
    /** Metric names per amplifier, built once: no string concatenation on every tick. */
    private static final String[] TICKS_AT_LEVEL = new String[MAX_LEVEL];
    static {
        for (int i = 0; i < MAX_LEVEL; i++) {
            TICKS_AT_LEVEL[i] = "ticks_radiation_" + (i + 1);
        }
    }

    /** Entities tracked individually in the current session; memory only, never written. */
    private static final Map<UUID, String> labels = new HashMap<>();
    private static int playerCount;
    private static int mobCount;
    // One "limit reached" event per kind and per session
    private static boolean playerLimitReached;
    private static boolean mobLimitReached;

    private RadiationTelemetry() {}

    /**
     * Breakdown of the radiation received by an entity during one tick (accumulation model, task 2 part 2):
     * every source is a <b>rate</b> that fills the accumulated dose.
     * Full adaptation of the metrics to this model (gain, decay, time at the contagion cap): task 3.
     *
     * @param items      rate of the carried items ({@code item_rate_factor} applied)
     * @param biome      rate of the biome ({@code biome_rate_factor} applied)
     * @param contagion  contact rate (uranium fluid, campfire, fan, pipe leak) + contagion rate from irradiated
     *                   entities (before the contagion cap)
     * @param gas        radioactive gas rate
     * @param resistance resistance 0..1 ({@code IRRADIATED_RESISTANCE}): only slows the gain
     * @param total      accumulated dose after this tick: the value compared with the thresholds
     */
    public record Dose(double items, double biome, double contagion, double gas, double resistance, double total) {}

    /**
     * Cheap guard for the caller: one field read outside a session, so the {@link Dose} is only
     * allocated while the module is recorded.
     *
     * @return {@code true} if the running session records the {@value RadiationTelemetryModule#ID} module
     */
    public static boolean isRecording() {
        return Telemetry.isRecording(RadiationTelemetryModule.ID);
    }

    /** Forgets every label and counter; called by the module at session start and stop. */
    static void reset() {
        labels.clear();
        playerCount = 0;
        mobCount = 0;
        playerLimitReached = false;
        mobLimitReached = false;
        protectedReported.clear();
        ContagionTelemetry.reset();
    }

    /**
     * Records one tick of exposure of an entity.
     *
     * @param entity      the entity
     * @param previousAmp amplifier of its Radiation effect before this tick, -1 if none
     * @param amp         amplifier computed for this tick, -1 if no effect
     * @param dose        dose breakdown of this tick
     */
    public static void onExposure(LivingEntity entity, int previousAmp, int amp, Dose dose) {
        // Not irradiated, and was not: nothing to record (most entities, most ticks)
        if (amp < 0 && previousAmp < 0) return;
        boolean player = entity instanceof Player;

        if (amp >= 0) {
            MetricSet all = Telemetry.metrics(RadiationTelemetryModule.ID, player ? ALL_PLAYERS : ALL_MOBS);
            all.inc(ticksAtLevel(amp));
            if (dose.gas() > 0) all.observe("gas_rate", dose.gas());
        }

        String label = labelFor(entity, player, amp);
        ContagionTelemetry.afterExposure(entity, dose, label);
        if (amp >= 0) recordProtection(entity, player, label, amp);
        if (label != null && amp >= 0) {
            MetricSet m = Telemetry.metrics(RadiationTelemetryModule.ID, Subject.of(label));
            m.inc(ticksAtLevel(amp));
            m.observe("dose", dose.total());
            m.gauge("items", dose.items());
            m.gauge("biome", dose.biome());
            m.gauge("contagion", dose.contagion());
            m.gauge("gas", dose.gas());
            m.gauge("resistance", dose.resistance());
        }

        if (amp != previousAmp) {
            // Tracked entities at INFO; the others at DEBUG, so a crowd does not flood the file
            EventBuilder event = Telemetry.event(RadiationCategory.EXPOSURE, label != null ? TelemetryLevel.INFO : TelemetryLevel.DEBUG)
                    .atBlock("exposure", entity.level(), entity.blockPosition())
                    .msg("radiation level changed");
            if (label != null) event.attr("entity", label);
            event.attr("type", entity) // reduced to <player> or the type id by the PrivacyFilter
                    // Display levels: 0 = no effect, 1 = Radiation I...
                    .attr("from", previousAmp + 1)
                    .attr("to", amp + 1)
                    .attr("total", dose.total())
                    .attr("items", dose.items())
                    .attr("biome", dose.biome())
                    .attr("contagion", dose.contagion())
                    .attr("gas", dose.gas())
                    .attr("resistance", dose.resistance());
            withProtection(event, "", entity)
                    .emit();
        }
    }

    /**
     * Counts the irradiated ticks of an entity that may never die from radiation, and reports it once per
     * session: such an entity can stay a contagion carrier forever.
     * <ul>
     *   <li>{@code invulnerable}: {@link LivingEntity#isInvulnerable()} (NBT {@code Invulnerable}, NPCs of
     *       other mods...): radiation damage never applies;</li>
     *   <li>{@code affected_by_potions=false}: see {@link #notAffectedByPotions} (armor stands...).</li>
     * </ul>
     * Not excluded from radiation: only observed, to measure how often it happens.
     */
    private static void recordProtection(LivingEntity entity, boolean player, @Nullable String label, int amp) {
        boolean invulnerable = entity.isInvulnerable();
        boolean notAffectedByPotions = notAffectedByPotions(entity);
        if (!invulnerable && !notAffectedByPotions) return;

        MetricSet all = Telemetry.metrics(RadiationTelemetryModule.ID, player ? ALL_PLAYERS : ALL_MOBS);
        if (invulnerable) all.inc("ticks_invulnerable");
        if (notAffectedByPotions) all.inc("ticks_not_affected_by_potions");

        // Once per entity and per session, even beyond the detail limits: the prime suspect of a contagion loop
        if (!protectedReported.add(entity.getUUID())) return;
        EventBuilder event = Telemetry.info(RadiationCategory.EXPOSURE)
                .atBlock("exposure", entity.level(), entity.blockPosition())
                .msg("protected entity irradiated");
        if (label != null) event.attr("entity", label);
        event.attr("type", entity)
                // Display level: 1 = Radiation I...
                .attr("level", amp + 1);
        withProtection(event, "", entity).emit();
    }

    /**
     * Adds the protection state of an entity to an event, only when it differs from the default:
     * {@code <prefix>invulnerable=true} and {@code <prefix>affected_by_potions=false}.
     *
     * @param prefix prefix of the attribute names, e.g. {@code carrier_} for the carrier of a contagion
     * @return the same event, for chaining
     */
    static EventBuilder withProtection(EventBuilder event, String prefix, LivingEntity entity) {
        if (entity.isInvulnerable()) event.attr(prefix + "invulnerable", true);
        if (notAffectedByPotions(entity)) event.attr(prefix + "affected_by_potions", false);
        return event;
    }

    /**
     * {@link LivingEntity#isAffectedByPotions()} is also {@code false} while an entity is dying (death
     * animation, about 20 ticks during which it still ticks): only a living entity counts as protected.
     */
    private static boolean notAffectedByPotions(LivingEntity entity) {
        return !entity.isDeadOrDying() && !entity.isAffectedByPotions();
    }

    /**
     * Label of an entity reached by a contagion, assigned now if it has none and the limit of its kind
     * allows it: the contagion irradiates it at its next tick anyway.
     *
     * @return the label, or {@code null} if the entity is only counted in the aggregated counters
     */
    @Nullable
    static String labelOf(LivingEntity entity) {
        return labelFor(entity, entity instanceof Player, 0);
    }

    /**
     * Label of a tracked entity. An entity gets one the first time it is irradiated, as long as the
     * limit of its kind is not reached; it then keeps it for the whole session.
     *
     * @return the label, or {@code null} if the entity is only counted in the aggregated counters
     */
    @Nullable
    private static String labelFor(LivingEntity entity, boolean player, int amp) {
        String label = labels.get(entity.getUUID());
        if (label != null || amp < 0) return label;

        int limit = player ? RadiationTelemetryModule.detailLimitPlayers() : RadiationTelemetryModule.detailLimitMobs();
        if ((player ? playerCount : mobCount) >= limit) {
            if (player ? !playerLimitReached : !mobLimitReached) {
                if (player) playerLimitReached = true;
                else mobLimitReached = true;
                Telemetry.info(RadiationCategory.EXPOSURE)
                        .msg("detail limit reached, aggregated counters only for new entities")
                        .attr("kind", player ? "players" : "mobs")
                        .attr("limit", limit)
                        .emit();
            }
            return null;
        }

        label = player ? "player_" + (++playerCount) : "mob_" + (++mobCount);
        labels.put(entity.getUUID(), label);
        withProtection(Telemetry.info(RadiationCategory.EXPOSURE)
                .msg("tracking started")
                .attr("entity", label)
                .attr("type", entity), "", entity)
                .emit();
        return label;
    }

    /** @return the {@code ticks_radiation_N} metric name of an amplifier (amplifier 0 = Radiation I) */
    private static String ticksAtLevel(int amp) {
        return TICKS_AT_LEVEL[Math.min(amp, MAX_LEVEL - 1)];
    }
}
