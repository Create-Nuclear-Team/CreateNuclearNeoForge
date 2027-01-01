package net.nuclearteam.createnuclear.content.radiation.telemetry;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.nuclearteam.createnuclear.CNAttachmentTypes;
import net.nuclearteam.createnuclear.CreateNuclear;
import net.nuclearteam.createnuclear.api.radiation.IContagionOrigin;
import net.nuclearteam.createnuclear.content.radiation.ContagionOrigin;
import net.nuclearteam.createnuclear.content.radiation.EntityRadiationSource;
import net.nuclearteam.createnuclear.content.radiation.capability.RadiationCapability;
import net.nuclearteam.createnuclear.foundation.telemetry.EventBuilder;
import net.nuclearteam.createnuclear.foundation.telemetry.Telemetry;
import net.nuclearteam.createnuclear.foundation.telemetry.api.Subject;
import net.nuclearteam.createnuclear.foundation.telemetry.api.TelemetryLevel;
import net.nuclearteam.createnuclear.foundation.telemetry.metrics.MetricSet;

import javax.annotation.Nullable;
import java.util.*;

/**
 * Contagion side of the {@value RadiationTelemetryModule#ID} module (accumulation model), called by
 * {@code RadiationCapability.applyContactRate} and {@code applyEntityContagion} (each application) and by
 * {@link RadiationTelemetry} (each exposure tick).
 * <p>
 * Two kinds of contagion, both <b>rates</b>:
 * <ul>
 *   <li><b>contact</b> (uranium fluid, campfire, fan, pipe leak, or an origin from another mod): a rate held
 *       {@code CONTACT_HOLD_TICKS} after the last call;</li>
 *   <li><b>entity sources</b>: every entity with a dose emits once per emission window
 *       ({@link EntityRadiationSource#EMISSION_INTERVAL} ticks), and the gain stops at the contagion cap
 *       ({@code contagion_coefficient × dose of the carrier}).</li>
 * </ul>
 * Metrics ({@code contagion}):
 * <ul>
 *   <li>applications and episode starts per origin ({@code applied_<origin>}, {@code started_<origin>}); the
 *       origin key is the id path for Create Nuclear ({@code applied_campfire}) and {@code <mod>_<path>} for another
 *       mod ({@code applied_<mod>_<origin>}), see {@link #keyOf(ResourceLocation)};</li>
 *   <li>contribution of each entity source: {@code entity_rate} (rate received), {@code entity_distance},
 *       {@code carrier_level} (display level, 1 = Radiation I), {@code carrier_strength}, {@code entity_blocked}
 *       (blocking crossed by the ray);</li>
 *   <li>rays stopped by walls: {@code entity_blocked_out} (target in range but no rate left) and
 *       {@code entity_blocked_out_value} (blocking crossed);</li>
 *   <li>cap: {@code ticks_entity_rate} (the entity receives an entity contagion rate), {@code ticks_entity_gaining}
 *       (that contagion adds dose), {@code ticks_entity_capped} (the cap cut it, fully or partly);</li>
 *   <li>chains: {@code generation} of each entity contagion, {@code chained} and {@code max_generation};</li>
 *   <li>episodes: {@code episode_ticks}, {@code episode_dose} (dose gained from entities during the episode).</li>
 * </ul>
 * Episode: consecutive ticks during which the entity receives a contagion rate (contact or entity). Events
 * ({@code contagion} category): {@code contagion started} and {@code contagion ended}, at INFO for tracked entities
 * and at DEBUG otherwise. Applications during an episode are only counted: a campfire applies its rate every tick.
 * {@code contagion ended} gives a {@code reason}: {@value #STOPPED} (normal end, the only one in the episode
 * distributions), {@code death}, the removal reason ({@code discarded}, {@code unloaded_to_chunk}...) through
 * {@link RadiationTelemetryEvents}, or {@code immune} when the entity becomes immune and loses its dose. The
 * {@code origin} and {@code last_origin} attributes use the same origin key as the metrics.
 * <p>
 * Generation: 0 for an entity irradiated by its own sources (items, biome, gas, contact, packet); an entity whose
 * dose only rises through entity contagion takes the generation of its most irradiated carrier + 1. The contagion is
 * {@code chained} when that carrier is itself generation 1 or more. With the cap, generation {@code n} stays below
 * {@code coefficient^n × dose of the original carrier}: the generations should stop growing quickly.
 * <p>
 * State is memory only, reset with the module. Server thread only.
 */
public final class ContagionTelemetry {
    /** Aggregated contagion counters. */
    static final Subject CONTAGION = Subject.of("contagion");

    /** Normal end of a contagion episode: no contagion rate any more. */
    static final String STOPPED = "stopped";

    /** Below this gap, a gain equals the uncapped entity gain (floating point noise). */
    private static final double EPSILON = 1e-9;

    /**
     * Metric names per origin id, built on first use: no string concatenation on every application. Kept across
     * resets (names only, no state). Server thread only, like the rest of this class.
     */
    private static final Map<ResourceLocation, OriginNames> NAMES = new HashMap<>();

    /** Contagion episodes in progress, by entity; memory only, never written. */
    private static final Map<UUID, Episode> episodes = new HashMap<>();
    /** Generation of every entity with a dose (absent = 0); memory only, never written. */
    private static final Map<UUID, Integer> generations = new HashMap<>();
    /** Most irradiated carrier of the current emission window, by target: gives the target's generation. */
    private static final Map<UUID, Candidate> candidates = new HashMap<>();
    private static int maxGeneration;

    /** One contagion episode: from the first contagion rate to the first tick without any. */
    private static final class Episode {
        final long start;
        IContagionOrigin origin;
        int applications = 1;
        double peakRate;
        long ticksCapped;
        double entityDose;

        private Episode(long start, IContagionOrigin origin, double rate) {
            this.start = start;
            this.origin = origin;
            this.peakRate = rate;
        }
    }

    /** Carrier giving the generation of a target for one emission window. */
    private record Candidate(long window, double carrierDose, int generation) {}

    /**
     * Names derived from one origin id.
     *
     * @param key     origin key, used as the {@code origin} / {@code last_origin} attribute
     * @param applied {@code applied_<key>}
     * @param started {@code started_<key>}
     */
    private record OriginNames(String key, String applied, String started) {}

    private ContagionTelemetry() {}

    /** Forgets every episode and chain; called through {@link RadiationTelemetry#reset()}. */
    static void reset() {
        episodes.clear();
        generations.clear();
        candidates.clear();
        maxGeneration = 0;
    }

    /**
     * A contact rate is applied (uranium fluid, campfire, fan, pipe leak, or an origin from another mod). Only
     * called while the module is recorded, on the server, for entities that can be irradiated.
     *
     * @param rate contact rate
     */
    public static void onContact(LivingEntity target, IContagionOrigin origin, double rate) {
        // A dying entity still ticks during its death animation: its episode was closed by onRemoved
        if (target.isDeadOrDying()) return;
        Telemetry.metrics(RadiationTelemetryModule.ID, CONTAGION).inc(namesOf(origin).applied());
        if (!refresh(target, origin, rate)) {
            startEpisode(target, origin, rate).emit();
        }
    }

    /**
     * An irradiated entity passes its contagion on (once per emission window and per carrier). Only called while
     * the module is recorded, on the server, for entities that can be irradiated.
     *
     * @param rate        rate given at the target's distance, before the cap
     * @param carrierDose accumulated dose of the carrier
     * @param cap         contagion cap given by this carrier ({@code contagion_coefficient × carrierDose})
     * @param blocked     sum of the blocking values crossed by the ray from the carrier (0 without walls)
     */
    public static void onEntityContagion(LivingEntity target, LivingEntity carrier, double rate, double carrierDose, double cap, double blocked) {
        // Same as onContact: no new episode during the death animation
        if (target.isDeadOrDying()) return;
        MetricSet m = Telemetry.metrics(RadiationTelemetryModule.ID, CONTAGION);
        m.inc(namesOf(ContagionOrigin.ENTITY).applied());

        int level = EntityRadiationSource.level(carrierDose);
        double distance = carrier.position().distanceTo(target.position());
        m.observe("entity_rate", rate);
        m.observe("entity_distance", distance);
        m.observe("entity_blocked", blocked);
        m.observe("carrier_level", level);
        m.observe("carrier_strength", EntityRadiationSource.strength(level));

        // Unknown carrier generation (dose saved before the session): counted as 0
        int carrierGeneration = generations.getOrDefault(carrier.getUUID(), 0);
        int generation = carrierGeneration + 1;
        boolean chained = carrierGeneration >= 1;
        if (chained) m.inc("chained");
        m.observe("generation", generation);
        maxGeneration = Math.max(maxGeneration, generation);
        m.gauge("max_generation", maxGeneration);

        // The most irradiated carrier of the window sets the cap, so it also gives the generation
        long window = Math.floorDiv(target.level().getGameTime(), EntityRadiationSource.EMISSION_INTERVAL);
        Candidate candidate = candidates.get(target.getUUID());
        if (candidate == null || candidate.window() != window || carrierDose > candidate.carrierDose()) {
            candidates.put(target.getUUID(), new Candidate(window, carrierDose, generation));
        }

        if (refresh(target, ContagionOrigin.ENTITY, rate)) return;

        EventBuilder event = startEpisode(target, ContagionOrigin.ENTITY, rate);
        String carrierLabel = RadiationTelemetry.labelOf(carrier);
        if (carrierLabel != null) event.attr("carrier", carrierLabel);
        event.attr("carrier_type", carrier)
                // Display level: 1 = Radiation I...
                .attr("carrier_level", level)
                .attr("carrier_dose", carrierDose)
                .attr("distance", distance)
                .attr("blocked", blocked)
                .attr("cap", cap)
                .attr("chained", chained)
                .attr("generation", generation);
        RadiationTelemetry.withProtection(event, "carrier_", carrier);
        event.emit();
    }

    /**
     * Counts an application during an episode in progress.
     *
     * @return {@code false} if the entity has no episode in progress: a new one must be started
     */
    private static boolean refresh(LivingEntity target, IContagionOrigin origin, double rate) {
        Episode episode = episodes.get(target.getUUID());
        if (episode == null) return false;
        episode.origin = origin;
        episode.applications++;
        episode.peakRate = Math.max(episode.peakRate, rate);
        return true;
    }

    /** Starts an episode and returns its {@code contagion started} event, to be completed and emitted. */
    private static EventBuilder startEpisode(LivingEntity target, IContagionOrigin origin, double rate) {
        episodes.put(target.getUUID(), new Episode(target.level().getGameTime(), origin, rate));
        OriginNames names = namesOf(origin);
        Telemetry.metrics(RadiationTelemetryModule.ID, CONTAGION).inc(names.started());

        String label = RadiationTelemetry.labelOf(target);
        EventBuilder event = Telemetry.event(RadiationCategory.CONTAGION, label != null ? TelemetryLevel.INFO : TelemetryLevel.DEBUG)
                .atBlock("contagion", target.level(), target.blockPosition())
                .msg("contagion started");
        if (label != null) event.attr("entity", label);
        event.attr("type", target) // reduced to <player> or the type id by the PrivacyFilter
                .attr("origin", names.key())
                .attr("rate", rate);
        RadiationTelemetry.withProtection(event, "", target);
        return event;
    }

    /**
     * After each exposure tick: generation of the entity, time spent at the contagion cap, and end of the episode
     * when no contagion rate is received any more.
     *
     * @param label label of the entity, {@code null} if it is not tracked individually
     */
    static void afterExposure(LivingEntity entity, RadiationTelemetry.Exposure e, @Nullable String label) {
        UUID id = entity.getUUID();
        updateGeneration(id, e);

        MetricSet m = Telemetry.metrics(RadiationTelemetryModule.ID, CONTAGION);
        if (e.entity() > 0) {
            // Every tick with an entity rate, so the share of capped ticks can be computed
            m.inc("ticks_entity_rate");
            if (e.entityGain() > EPSILON) m.inc("ticks_entity_gaining");
            if (e.entityCapped()) m.inc("ticks_entity_capped");
        }

        Episode episode = episodes.get(id);
        if (episode == null) return;
        if (e.contact() > 0 || e.entity() > 0) {
            if (e.entityCapped()) episode.ticksCapped++;
            episode.entityDose += e.entityGain();
            return;
        }

        episodes.remove(id);
        endEpisode(entity, episode, label, e.dose(), STOPPED);
    }

    /**
     * Generation 0 as soon as the entity gains from its own sources; the carrier's generation + 1 when its dose
     * only rises through entity contagion; unchanged otherwise (decay, cap reached). Forgotten at dose 0.
     */
    private static void updateGeneration(UUID id, RadiationTelemetry.Exposure e) {
        if (e.dose() <= 0) {
            generations.remove(id);
            candidates.remove(id);
            return;
        }
        if (e.gain() - e.entityGain() > EPSILON) {
            generations.remove(id);
        } else if (e.entityGain() > EPSILON) {
            Candidate candidate = candidates.get(id);
            if (candidate != null) generations.put(id, candidate.generation());
        }
    }

    /** The entity gained dose outside the radiation tick (dose packet): its own source, generation 0. */
    static void onOwnDose(LivingEntity entity) {
        generations.remove(entity.getUUID());
    }

    /**
     * An entity source reaches a target in range, but the walls on the way leave no rate: nothing is applied.
     * Counted only, no event: it happens on every emission while the target stays behind the wall. Also counts
     * targets that cannot be irradiated (immune), which are only filtered in
     * {@link RadiationCapability#applyEntityContagion}.
     *
     * @param blocked sum of the blocking values crossed by the ray
     */
    public static void onEntityBlocked(double blocked) {
        MetricSet m = Telemetry.metrics(RadiationTelemetryModule.ID, CONTAGION);
        m.inc("entity_blocked_out");
        m.observe("entity_blocked_out_value", blocked);
    }

    /** @return the names of this origin, built on its first use */
    private static OriginNames namesOf(IContagionOrigin origin) {
        return NAMES.computeIfAbsent(origin.id(), id -> {
            String key = keyOf(id);
            return new OriginNames(key, "applied_" + key, "started_" + key);
        });
    }

    /**
     * Origin key used in metric names and attributes: the path alone for Create Nuclear ({@code campfire}),
     * {@code <namespace>_<path>} for another mod. Characters other than lower case letters, digits and {@code _}
     * ({@code /}, {@code .}, {@code -} allowed in ids) become {@code _}, so the key stays a plain metric name.
     */
    static String keyOf(ResourceLocation id) {
        String key = CreateNuclear.MOD_ID.equals(id.getNamespace()) ? id.getPath() : String.join("_", id.getNamespace(), id.getPath());
        return key.replaceAll("[^a-z0-9_]", "_");
    }

    /**
     * Emits {@code contagion ended}. The episode distributions only take normal ends ({@value #STOPPED}): a death
     * or an unload cuts the episode short and would skew them.
     *
     * @param label  label of the entity, {@code null} if it is not tracked individually
     * @param dose   accumulated dose of the entity at the end
     * @param reason {@value #STOPPED}, {@code death}, {@code immune} or the removal reason ({@code discarded}, {@code unloaded_to_chunk}...)
     */
    private static void endEpisode(LivingEntity entity, Episode episode, @Nullable String label, double dose, String reason) {
        long ticks = entity.level().getGameTime() - episode.start;
        if (STOPPED.equals(reason)) {
            MetricSet m = Telemetry.metrics(RadiationTelemetryModule.ID, CONTAGION);
            m.observe("episode_ticks", ticks);
            m.observe("episode_dose", episode.entityDose);
        }

        EventBuilder event = Telemetry.event(RadiationCategory.CONTAGION, label != null ? TelemetryLevel.INFO : TelemetryLevel.DEBUG)
                .atBlock("contagion", entity.level(), entity.blockPosition())
                .msg("contagion ended");
        if (label != null) event.attr("entity", label);
        event.attr("type", entity)
                .attr("reason", reason)
                .attr("ticks", ticks)
                .attr("applications", episode.applications)
                .attr("last_origin", namesOf(episode.origin).key())
                .attr("peak_rate", episode.peakRate)
                .attr("ticks_capped", episode.ticksCapped)
                .attr("entity_dose", episode.entityDose)
                .attr("dose", dose)
                .attr("generation", generations.getOrDefault(entity.getUUID(), 0))
                .emit();
    }

    /**
     * The entity died, left its level or became immune: closes its episode and forgets its generation. If it comes back (chunk
     * reloaded), its generation counts as 0, like a dose saved before the session.
     *
     * @param reason {@code death}, {@code immune} or the removal reason in lower case
     */
    static void onRemoved(LivingEntity entity, String reason) {
        UUID id = entity.getUUID();
        Episode episode = episodes.remove(id);
        if (episode != null) {
            double dose = entity.getExistingData(CNAttachmentTypes.RADIATION).map(RadiationCapability::getDose).orElse(0D);
            endEpisode(entity, episode, RadiationTelemetry.existingLabel(entity), dose, reason);
        }
        generations.remove(id);
        candidates.remove(id);
    }

    /** @return the contagion generation of an entity, 0 if unknown or irradiated by its own sources */
    static int generationOf(UUID id) {
        return generations.getOrDefault(id, 0);
    }
}
