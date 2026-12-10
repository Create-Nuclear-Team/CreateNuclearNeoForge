package net.nuclearteam.createnuclear.content.radiation.telemetry;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.nuclearteam.createnuclear.CNEffects;
import net.nuclearteam.createnuclear.content.radiation.ContagionOrigin;
import net.nuclearteam.createnuclear.foundation.telemetry.EventBuilder;
import net.nuclearteam.createnuclear.foundation.telemetry.Telemetry;
import net.nuclearteam.createnuclear.foundation.telemetry.api.Subject;
import net.nuclearteam.createnuclear.foundation.telemetry.api.TelemetryLevel;
import net.nuclearteam.createnuclear.foundation.telemetry.metrics.MetricSet;

import javax.annotation.Nullable;
import java.util.*;

/**
 * Contagion side of the {@value RadiationTelemetryModule#ID} module, called by
 * {@code RadiationCapability.applyContactRate / applyEntityContagion} (each application) and by {@link RadiationTelemetry}
 * (each exposure tick).
 * <ul>
 *   <li>metrics ({@code contagion}): applications and episode starts per origin
 *       ({@code applied_<origin>}, {@code started_<origin>}); for entity contagion, {@code chained},
 *       {@code generation} and {@code max_generation}; the length of each episode ({@code episode_ticks});</li>
 *   <li>events ({@code contagion} category): {@code contagion started} and {@code contagion ended}, at INFO
 *       for tracked entities and at DEBUG otherwise. Refreshes of an active contagion are only counted:
 *       a campfire applies it every tick.</li>
 * </ul>
 * Chain: an entity is "contagion only" when it would not be irradiated without its contagion (no item,
 * biome or gas dose). Contagion passed on by such an entity is {@code chained}, and its generation is the
 * carrier's + 1 (generation 1: carrier irradiated by its own sources; 0: block or fluid source).
 * A generation that keeps growing means the contagion sustains itself.
 * <p>
 * State is memory only, reset with the module. Server thread only.
 */
public final class ContagionTelemetry {
    /** Aggregated contagion counters. */
    static final Subject CONTAGION = Subject.of("contagion");

    /** Metric names per origin, built once: no string concatenation on every application. */
    private static final String[] APPLIED = namesPerOrigin("applied_");
    private static final String[] STARTED = namesPerOrigin("started_");

    /** Contagion episodes started during the session, by entity; memory only, never written. */
    private static final Map<UUID, Episode> episodes = new HashMap<>();
    /** Entities irradiated by their contagion only, as of their last exposure tick. */
    private static final Set<UUID> contagionOnly = new HashSet<>();
    private static int maxGeneration;

    /** One contagion episode: from the first application to the tick the contagion runs out. */
    private static final class Episode {
        final long start;
        ContagionOrigin origin;
        int generation;
        int applications = 1;

        private Episode(long start, ContagionOrigin origin, int generation) {
            this.start = start;
            this.origin = origin;
            this.generation = generation;
        }
    }

    private ContagionTelemetry() {}

    /** Forgets every episode; called through {@link RadiationTelemetry#reset()}. */
    static void reset() {
        episodes.clear();
        contagionOnly.clear();
        maxGeneration = 0;
    }

    /**
     * A contagion is applied to an entity. Only called while the module is recorded, on the server,
     * for entities that can be irradiated (the apply methods check it first).
     *
     * @param carrier       the irradiated entity passing it on, {@code null} for a block or fluid source
     * @param dose          dose of the contagion
     * @param durationTicks duration of the contagion
     * @param active        {@code true} if the entity already had a contagion (refresh)
     */
    public static void onContagion(LivingEntity target, @Nullable LivingEntity carrier, ContagionOrigin origin, double dose, int durationTicks, boolean active) {
        MetricSet m = Telemetry.metrics(RadiationTelemetryModule.ID, CONTAGION);
        m.inc(APPLIED[origin.ordinal()]);

        boolean chained = false;
        int generation = 0;
        if (carrier != null) {
            chained = contagionOnly.contains(carrier.getUUID());
            Episode carrierEpisode = episodes.get(carrier.getUUID());
            // Unknown carrier generation (contagion started before the session): counted as 0
            generation = chained ? (carrierEpisode != null ? carrierEpisode.generation : 0) + 1 : 1;
            if (chained) m.inc("chained");
            m.observe("generation", generation);
            maxGeneration = Math.max(maxGeneration, generation);
            m.gauge("max_generation", maxGeneration);
        }

        UUID id = target.getUUID();
        Episode episode = episodes.get(id);
        if (active) {
            // Refresh: counted only. An episode started before the session stays unknown.
            if (episode != null) {
                episode.origin = origin;
                episode.generation = generation;
                episode.applications++;
            }
            return;
        }

        episodes.put(id, new Episode(target.level().getGameTime(), origin, generation));
        m.inc(STARTED[origin.ordinal()]);

        String label = RadiationTelemetry.labelOf(target);
        EventBuilder event = Telemetry.event(RadiationCategory.CONTAGION, label != null ? TelemetryLevel.INFO : TelemetryLevel.DEBUG)
                .atBlock("contagion", target.level(), target.blockPosition())
                .msg("contagion started");
        if (label != null) event.attr("entity", label);
        event.attr("type", target) // reduced to <player> or the type id by the PrivacyFilter
                .attr("origin", origin.id())
                .attr("dose", dose)
                .attr("duration_ticks", durationTicks);
        RadiationTelemetry.withProtection(event, "", target);
        if (carrier != null) {
            String carrierLabel = RadiationTelemetry.labelOf(carrier);
            if (carrierLabel != null) event.attr("carrier", carrierLabel);
            MobEffectInstance effect = carrier.getEffect(CNEffects.RADIATION);
            event.attr("carrier_type", carrier)
                    // Display level: 0 = no effect, 1 = Radiation I...
                    .attr("carrier_level", effect != null ? effect.getAmplifier() + 1 : 0)
                    .attr("chained", chained)
                    .attr("generation", generation);
            RadiationTelemetry.withProtection(event, "carrier_", carrier);
        }
        event.emit();
    }

    /**
     * After each exposure tick of an irradiated entity: updates its "contagion only" state and closes
     * its episode when the contagion has run out.
     *
     * @param label label of the entity, {@code null} if it is not tracked individually
     */
    static void afterExposure(LivingEntity entity, RadiationTelemetry.Dose dose, @Nullable String label) {
        UUID id = entity.getUUID();
        if (dose.contagion() > 0) {
            // Any own dose above 0 gives at least Radiation I (resistance is below 1 for irradiable entities)
            if (dose.items() + dose.biome() + dose.gas() > 0) contagionOnly.remove(id);
            else contagionOnly.add(id);
            return;
        }

        contagionOnly.remove(id);
        Episode episode = episodes.remove(id);
        if (episode == null) return;

        long ticks = entity.level().getGameTime() - episode.start;
        Telemetry.metrics(RadiationTelemetryModule.ID, CONTAGION).observe("episode_ticks", ticks);

        EventBuilder event = Telemetry.event(RadiationCategory.CONTAGION, label != null ? TelemetryLevel.INFO : TelemetryLevel.DEBUG)
                .atBlock("contagion", entity.level(), entity.blockPosition())
                .msg("contagion ended");
        if (label != null) event.attr("entity", label);
        event.attr("type", entity)
                .attr("ticks", ticks)
                .attr("applications", episode.applications)
                .attr("last_origin", episode.origin.id())
                .attr("generation", episode.generation)
                .emit();
    }

    /** @return one metric name per origin ({@code prefix + id}), indexed by ordinal */
    private static String[] namesPerOrigin(String prefix) {
        ContagionOrigin[] origins = ContagionOrigin.values();
        String[] names = new String[origins.length];
        for (ContagionOrigin origin : origins) {
            names[origin.ordinal()] = prefix + origin.id();
        }
        return names;
    }
}
