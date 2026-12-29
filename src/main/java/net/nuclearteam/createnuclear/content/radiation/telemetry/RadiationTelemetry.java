package net.nuclearteam.createnuclear.content.radiation.telemetry;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.nuclearteam.createnuclear.CNAttachmentTypes;
import net.nuclearteam.createnuclear.CNDamageTypes;
import net.nuclearteam.createnuclear.CNEffects;
import net.nuclearteam.createnuclear.content.radiation.capability.RadiationCapability;
import net.nuclearteam.createnuclear.foundation.telemetry.EventBuilder;
import net.nuclearteam.createnuclear.foundation.telemetry.Telemetry;
import net.nuclearteam.createnuclear.foundation.telemetry.api.Subject;
import net.nuclearteam.createnuclear.foundation.telemetry.api.TelemetryLevel;
import net.nuclearteam.createnuclear.foundation.telemetry.metrics.MetricSet;

import javax.annotation.Nullable;
import java.util.*;

/**
 * Exposure side of the {@value RadiationTelemetryModule#ID} module, called by
 * {@code RadiationCapability.tickRadiation} for every entity with a dose or receiving radiation.
 * <p>
 * Follows the <b>accumulation model</b> (task 2): every source is a rate, the rates fill an accumulated dose, and
 * the Radiation level follows that dose. Two levels of detail, recorded at the same time:
 * <ul>
 *   <li><b>aggregated</b>, always: subjects {@code all_players} and {@code all_mobs}.
 *     <ul>
 *       <li>ticks spent at each Radiation level ({@code ticks_radiation_N}), and with a dose but no effect
 *           ({@code ticks_dose_no_effect}: resistance 1 or mutant);</li>
 *       <li>phase of the dose: {@code ticks_gaining}, {@code ticks_holding} (decay delay), {@code ticks_decaying},
 *           {@code ticks_at_max_dose};</li>
 *       <li>distributions: {@code total_rate} and {@code gas_rate} (ticks with a rate), {@code gain} (dose gained per
 *           tick, resistance and contagion cap applied), {@code dose} (accumulated, ticks with a dose);</li>
 *       <li>{@code dose_avoided}: total dose kept away by the resistance since the session start;</li>
 *       <li>irradiation episodes (dose from 0 back to 0): {@code irradiation_ticks}, {@code recovery_ticks}
 *           (from the last gain to 0), {@code peak_dose};</li>
 *       <li>dose packets (potions, yellowcake, {@code /effect}): {@code packets}, {@code packet_dose};</li>
 *       <li>radiation damage (every 10 ticks): {@code damage_hits}, {@code damage_hits_ignored} (refused by
 *           {@code hurt}: invulnerability frames started by another source, creative...), {@code damage_lost}
 *           (health actually lost per hit), {@code damage_reduced} (cut after the resistance: Resistance effect,
 *           frames, other mods; armor and enchantments are bypassed), and the session totals
 *           {@code damage_taken} / {@code damage_avoided} (kept away by the resistance);</li>
 *       <li>deaths of irradiated entities: {@code deaths_radiation}, {@code deaths_fan_radiation},
 *           {@code deaths_other}, {@code death_irradiation_ticks}; per entity type in the subject {@code deaths}.</li>
 *     </ul></li>
 *   <li><b>per entity</b>, for the first entities with a dose in the session, up to {@code detail_limit_players}
 *       players and {@code detail_limit_mobs} mobs: an anonymous label ({@code player_1}, {@code mob_3}),
 *       its own ticks per level, its accumulated dose, its rate breakdown and its level changes at INFO. Separate
 *       limits, so a group of mobs can never take the players' slots.</li>
 *   <li><b>protected entities</b> ({@code isInvulnerable}, not {@code isAffectedByPotions}): counted in
 *       {@code ticks_invulnerable} / {@code ticks_not_affected_by_potions}, and reported once per session
 *       by {@code protected entity irradiated}, whatever the detail limits.</li>
 * </ul>
 * Privacy: a label is only valid for one session. The UUID -> label map stays in memory and is never
 * written; the entity itself is passed to the event so the {@code PrivacyFilter} reduces it to
 * {@code <player>} or its type id.
 * <p>
 * Each exposure tick is also passed to {@link ContagionTelemetry} (contagion episodes, chains, cap).
 * Deaths and entities leaving their level come from {@link RadiationTelemetryEvents}: they close the episodes, with
 * a {@code reason} ({@value #RECOVERED} for a normal end, {@value #DEATH}, {@code discarded}, {@code unloaded_to_chunk}...);
 * {@code tickRadiation} closes them with {@value #IMMUNE} when an entity becomes immune and loses its dose.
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

    /** Irradiation episodes in progress (dose above 0), by entity; memory only, never written. */
    private static final Map<UUID, Irradiation> irradiations = new HashMap<>();
    /** Dose kept away by the resistance since the session start (counters are integers, hence a gauge). */
    private static double avoidedPlayers;
    private static double avoidedMobs;

    /** Deaths per cause and entity type ({@code <cause>_<namespace>_<path>}, e.g. {@code radiation_minecraft_bat}). */
    static final Subject DEATHS = Subject.of("deaths");
    /** Normal end of an irradiation: the dose is back to 0. */
    static final String RECOVERED = "recovered";
    /** End of an episode because the entity died. */
    static final String DEATH = "death";
    /** End of an episode because the entity became immune (spectator, blacklist, radiation disabled): its dose is dropped. */
    public static final String IMMUNE = "immune";

    /** Radiation damage since the session start: health actually lost, and damage kept away by the resistance. */
    private static double damageTakenPlayers;
    private static double damageTakenMobs;
    private static double damageAvoidedPlayers;
    private static double damageAvoidedMobs;

    /** One irradiation episode: from the first gain (dose above 0) to the tick the dose is back to 0. */
    private static final class Irradiation {
        final long start;
        long lastGain;
        double peakDose;
        int peakLevel;

        private Irradiation(long start) {
            this.start = start;
            this.lastGain = start;
        }
    }

    private RadiationTelemetry() {}

    /**
     * What happened to an entity during one radiation tick (accumulation model, task 2).
     * Rates are before resistance; gains are the dose actually added this tick.
     *
     * @param items        rate of the carried items ({@code item_rate_factor} applied)
     * @param biome        rate of the place: explosion zone, or biome ({@code biome_rate_factor} applied)
     * @param gas          radioactive gas rate
     * @param contact      contact rate (uranium fluid, campfire, fan, pipe leak)
     * @param entity       contagion rate received from irradiated entities, before the contagion cap
     * @param entityCap    contagion cap: dose above which the entity contagion adds nothing (0 if none)
     * @param resistance   resistance 0..1 ({@code IRRADIATED_RESISTANCE})
     * @param gain         dose gained this tick, all sources (resistance and contagion cap applied)
     * @param entityGain   part of {@code gain} coming from the entity contagion
     * @param entityCapped {@code true} if the contagion cap cut the entity contagion this tick
     * @param avoided      dose kept away by the resistance this tick (entity contagion counted before its cap)
     * @param doseBefore   accumulated dose before this tick
     * @param dose         accumulated dose after this tick: the value compared with the thresholds
     * @param maxDose      {@code max_dose}
     * @param decayDelay   ticks left before the dose starts decreasing
     */
    public record Exposure(double items, double biome, double gas, double contact, double entity, double entityCap,
                           double resistance, double gain, double entityGain, boolean entityCapped, double avoided,
                           double doseBefore, double dose, double maxDose, int decayDelay) {
        /** @return the total rate received, before resistance and contagion cap */
        public double totalRate() {
            return items + biome + gas + contact + entity;
        }

        /** @return the rate of the entity's own sources: everything except the contagion between entities */
        public double ownRate() {
            return items + biome + gas + contact;
        }
    }

    /**
     * Cheap guard for the caller: one field read outside a session, so the {@link Exposure} is only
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
        irradiations.clear();
        avoidedPlayers = 0;
        avoidedMobs = 0;
        damageTakenPlayers = 0;
        damageTakenMobs = 0;
        damageAvoidedPlayers = 0;
        damageAvoidedMobs = 0;
        ContagionTelemetry.reset();
    }

    /**
     * Records one radiation tick of an entity.
     *
     * @param entity      the entity
     * @param previousAmp amplifier of its Radiation effect before this tick, -1 if none
     * @param amp         amplifier computed for this tick, -1 if no effect (no dose, resistance 1, mutant)
     * @param e           what happened during this tick
     */
    public static void onExposure(LivingEntity entity, int previousAmp, int amp, Exposure e) {
        // A dying entity still ticks during its death animation: its episodes were closed by onDeath
        if (entity.isDeadOrDying()) return;
        // No dose, no rate, no effect: nothing to record (most entities, most ticks)
        if (e.dose() <= 0 && e.doseBefore() <= 0 && e.totalRate() <= 0 && previousAmp < 0) return;
        boolean player = entity instanceof Player;
        boolean irradiated = e.dose() > 0;

        MetricSet all = Telemetry.metrics(RadiationTelemetryModule.ID, player ? ALL_PLAYERS : ALL_MOBS);
        recordAggregated(all, player, amp, e);

        String label = labelFor(entity, player, irradiated);
        trackIrradiation(entity, amp, e);
        ContagionTelemetry.afterExposure(entity, e, label);
        if (irradiated) recordProtection(entity, player, label, amp);
        if (label != null && irradiated) {
            MetricSet m = Telemetry.metrics(RadiationTelemetryModule.ID, Subject.of(label));
            if (amp >= 0) m.inc(ticksAtLevel(amp));
            else m.inc("ticks_dose_no_effect");
            m.observe("dose", e.dose());
            if (e.gain() > 0) m.observe("gain", e.gain());
            m.gauge("items", e.items());
            m.gauge("biome", e.biome());
            m.gauge("gas", e.gas());
            m.gauge("contact", e.contact());
            m.gauge("entity", e.entity());
            m.gauge("entity_cap", e.entityCap());
            m.gauge("resistance", e.resistance());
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
                    .attr("dose", e.dose())
                    .attr("gain", e.gain());
            withRates(event, e);
            withProtection(event, "", entity)
                    .emit();
        }
    }

    /** Aggregated counters and distributions of one tick ({@code all_players} or {@code all_mobs}). */
    private static void recordAggregated(MetricSet all, boolean player, int amp, Exposure e) {
        if (amp >= 0) all.inc(ticksAtLevel(amp));
        else if (e.dose() > 0) all.inc("ticks_dose_no_effect");

        double rate = e.totalRate();
        if (rate > 0) all.observe("total_rate", rate);
        if (e.gas() > 0) all.observe("gas_rate", e.gas());

        if (e.gain() > 0) {
            all.inc("ticks_gaining");
            all.observe("gain", e.gain());
        } else if (e.dose() > 0) {
            // Same rule as tickRadiation: no gain, the delay runs first, then the dose decreases
            all.inc(e.dose() < e.doseBefore() ? "ticks_decaying" : "ticks_holding");
        }
        if (e.dose() > 0) all.observe("dose", e.dose());
        if (e.dose() >= e.maxDose()) all.inc("ticks_at_max_dose");

        if (e.avoided() > 0) {
            if (player) all.gauge("dose_avoided", avoidedPlayers += e.avoided());
            else all.gauge("dose_avoided", avoidedMobs += e.avoided());
        }
    }

    /**
     * Follows an irradiation episode, from the first dose to the return to 0: its length, the time it took to
     * recover after the last gain, and its peak. Ended with {@value #RECOVERED} when the dose is back to 0; a death
     * or a removal ends it through {@link #onDeath} / {@link #onRemoved}.
     */
    private static void trackIrradiation(LivingEntity entity, int amp, Exposure e) {
        UUID id = entity.getUUID();
        long now = entity.level().getGameTime();
        Irradiation irradiation = irradiations.get(id);

        if (e.dose() > 0) {
            if (irradiation == null) {
                // A dose saved before the session (doseBefore > 0) counts from now: its start is unknown
                irradiation = new Irradiation(now);
                irradiations.put(id, irradiation);
            }
            if (e.gain() > 0) irradiation.lastGain = now;
            irradiation.peakDose = Math.max(irradiation.peakDose, e.dose());
            irradiation.peakLevel = Math.max(irradiation.peakLevel, amp + 1);
            return;
        }
        if (irradiation == null) return;

        irradiations.remove(id);
        endIrradiation(entity, irradiation, RECOVERED);
    }

    /**
     * Emits {@code irradiation ended}. The length distributions only take normal ends ({@value #RECOVERED}):
     * an unload cuts the episode short and would skew the recovery time.
     *
     * @param reason {@value #RECOVERED}, {@value #IMMUNE} or the removal reason ({@code discarded}, {@code unloaded_to_chunk}...)
     */
    private static void endIrradiation(LivingEntity entity, Irradiation irradiation, String reason) {
        boolean player = entity instanceof Player;
        String label = labelFor(entity, player, false);
        long now = entity.level().getGameTime();
        long ticks = now - irradiation.start;
        long recovery = now - irradiation.lastGain;
        boolean recovered = RECOVERED.equals(reason);

        if (recovered) {
            MetricSet all = Telemetry.metrics(RadiationTelemetryModule.ID, player ? ALL_PLAYERS : ALL_MOBS);
            all.observe("irradiation_ticks", ticks);
            all.observe("recovery_ticks", recovery);
            all.observe("peak_dose", irradiation.peakDose);
        }

        EventBuilder event = Telemetry.event(RadiationCategory.EXPOSURE, label != null ? TelemetryLevel.INFO : TelemetryLevel.DEBUG)
                .atBlock("exposure", entity.level(), entity.blockPosition())
                .msg("irradiation ended");
        if (label != null) event.attr("entity", label);
        event.attr("type", entity)
                .attr("reason", reason)
                .attr("ticks", ticks);
        if (recovered) event.attr("recovery_ticks", recovery);
        event.attr("peak_dose", irradiation.peakDose)
                // Display level: 0 = never had the effect (resistance 1, mutant), 1 = Radiation I...
                .attr("peak_level", irradiation.peakLevel)
                .emit();
    }

    /**
     * A dose packet was added ({@code RadiationCapability.addDosePacket}: potion, yellowcake, {@code /effect},
     * addons). Only called while the module is recorded.
     *
     * @param amount          packet before resistance
     * @param afterResistance packet after resistance
     * @param gained          dose actually added (resistance and {@code max_dose} applied)
     * @param dose            accumulated dose after the packet
     */
    public static void onDosePacket(LivingEntity entity, double amount, double afterResistance, double gained, double dose) {
        boolean player = entity instanceof Player;
        MetricSet all = Telemetry.metrics(RadiationTelemetryModule.ID, player ? ALL_PLAYERS : ALL_MOBS);
        all.inc("packets");
        if (gained > 0) ContagionTelemetry.onOwnDose(entity);
        all.observe("packet_dose", gained);
        double avoided = amount - afterResistance;
        if (avoided > 0) {
            if (player) all.gauge("dose_avoided", avoidedPlayers += avoided);
            else all.gauge("dose_avoided", avoidedMobs += avoided);
        }

        String label = labelFor(entity, player, dose > 0);
        EventBuilder event = Telemetry.event(RadiationCategory.EXPOSURE, label != null ? TelemetryLevel.INFO : TelemetryLevel.DEBUG)
                .atBlock("exposure", entity.level(), entity.blockPosition())
                .msg("dose packet");
        if (label != null) event.attr("entity", label);
        event.attr("type", entity)
                .attr("amount", amount)
                .attr("gained", gained)
                .attr("dose", dose)
                .emit();
    }

    /**
     * One radiation damage tick ({@code RadiationEffect.applyEffectTick}, every 10 ticks). Only called while the
     * module is recorded, on the server.
     *
     * @param requested       damage before resistance ({@code 2^amplifier})
     * @param afterResistance damage passed to {@code hurt}
     * @param hit             result of {@code hurt}: {@code false} if the hit was ignored (invulnerability frames,
     *                        invulnerable entity, creative player)
     * @param lost            health and absorption actually lost (Resistance effect and other mods applied; armor
     *                        and enchantments are bypassed)
     */
    public static void onRadiationDamage(LivingEntity entity, float requested, float afterResistance, boolean hit, float lost) {
        boolean player = entity instanceof Player;
        MetricSet all = Telemetry.metrics(RadiationTelemetryModule.ID, player ? ALL_PLAYERS : ALL_MOBS);
        all.inc("damage_hits");
        if (!hit) all.inc("damage_hits_ignored");
        // Armor and enchantments are bypassed: what the Resistance effect, the frames (only the difference with the
        // previous hit) or other mods cut after the resistance
        else if (lost < afterResistance) all.observe("damage_reduced", afterResistance - lost);

        if (lost > 0) {
            all.observe("damage_lost", lost);
            all.gauge("damage_taken", player ? (damageTakenPlayers += lost) : (damageTakenMobs += lost));
        }
        float avoided = requested - afterResistance;
        if (avoided > 0) {
            all.gauge("damage_avoided", player ? (damageAvoidedPlayers += avoided) : (damageAvoidedMobs += avoided));
        }
    }

    /**
     * An entity died ({@code LivingDeathEvent}, not cancelled). Counts the death when radiation killed it or when it
     * was irradiated, reports it with {@code irradiated entity died}, and closes its episodes with {@value #DEATH}.
     * Only called while the module is recorded, on the server.
     *
     * @param source the damage that killed the entity: gives the cause ({@code radiation}, {@code fan_radiation},
     *               {@code other})
     */
    public static void onDeath(LivingEntity entity, DamageSource source) {
        String cause = source.is(CNDamageTypes.RADIATION)
                ? "radiation"
                : source.is(CNDamageTypes.FAN_RADIATION)
                    ? "fan_radiation"
                    : "other";
        double dose = entity.getExistingData(CNAttachmentTypes.RADIATION).map(RadiationCapability::getDose).orElse(0D);
        UUID id = entity.getUUID();
        Irradiation irradiation = irradiations.remove(id);

        // Deaths unrelated to radiation are not recorded, only a contagion episode in progress is closed
        if (cause.equals("other") && dose <= 0 && irradiation == null) {
            ContagionTelemetry.onRemoved(entity, DEATH);
            return;
        }

        boolean player = entity instanceof Player;
        MetricSet all = Telemetry.metrics(RadiationTelemetryModule.ID, player ? ALL_PLAYERS : ALL_MOBS);
        all.inc(String.join("_", "deaths", cause));
        // Type id, never a player's identity: minecraft:player for every player
        String type = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString().replace(':', '_');
        Telemetry.metrics(RadiationTelemetryModule.ID, DEATHS).inc(String.join("_", cause, type));

        String label = labelFor(entity, player, false);
        MobEffectInstance effect = entity.getEffect(CNEffects.RADIATION);
        EventBuilder event = Telemetry.event(RadiationCategory.CONSEQUENCE, label != null ? TelemetryLevel.INFO : TelemetryLevel.DEBUG)
                .atBlock("consequence", entity.level(), entity.blockPosition())
                .msg("irradiated entity died");
        if (label != null) event.attr("entity", label);
        event.attr("type", entity)
                .attr("cause", cause)
                .attr("dose", dose)
                // Display level: 0 = no effect, 1 = Radiation I...
                .attr("level", effect == null ? 0 : effect.getAmplifier() + 1)
                .attr("max_health", entity.getMaxHealth());
        if (irradiation != null) {
            long ticks = entity.level().getGameTime() - irradiation.start;
            all.observe("death_irradiation_ticks", ticks);
            event.attr("irradiation_ticks", ticks)
                    .attr("peak_dose", irradiation.peakDose);
        }
        // Read before onRemoved, which forgets the generation
        event.attr("generation", ContagionTelemetry.generationOf(id));
        withProtection(event, "", entity).emit();

        // The irradiation was removed above: its end is this event, not an "irradiation ended"
        ContagionTelemetry.onRemoved(entity, DEATH);
    }

    /**
     * An entity left its level without dying (despawn, chunk unload, player logout), or became immune and lost its
     * dose ({@code RadiationCapability.tickRadiation}): closes its episodes. Only called while the module is
     * recorded, on the server.
     *
     * @param reason removal reason in lower case ({@code discarded}, {@code unloaded_to_chunk}, {@code unloaded_with_player}...)
     *               or {@value #IMMUNE}
     */
    public static void onRemoved(LivingEntity entity, String reason) {
        Irradiation irradiation = irradiations.remove(entity.getUUID());
        if (irradiation != null) endIrradiation(entity, irradiation, reason);
        ContagionTelemetry.onRemoved(entity, reason);
    }

    /** @return the label of an entity already tracked, without assigning one; {@code null} otherwise */
    @Nullable
    static String existingLabel(LivingEntity entity) {
        return labels.get(entity.getUUID());
    }

    /** Adds the rate breakdown of a tick to an event, rates of 0 left out. */
    static EventBuilder withRates(EventBuilder event, Exposure e) {
        if (e.items() > 0) event.attr("items", e.items());
        if (e.biome() > 0) event.attr("biome", e.biome());
        if (e.gas() > 0) event.attr("gas", e.gas());
        if (e.contact() > 0) event.attr("contact", e.contact());
        if (e.entity() > 0) event.attr("entity_rate", e.entity()).attr("entity_cap", e.entityCap());
        if (e.resistance() > 0) event.attr("resistance", e.resistance());
        return event;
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
                // Display level: 0 = no effect, 1 = Radiation I...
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
     * allows it: the contagion gives it a dose at its next tick anyway.
     *
     * @return the label, or {@code null} if the entity is only counted in the aggregated counters
     */
    @Nullable
    static String labelOf(LivingEntity entity) {
        return labelFor(entity, entity instanceof Player, true);
    }

    /**
     * Label of a tracked entity. An entity gets one the first time it has a dose, as long as the
     * limit of its kind is not reached; it then keeps it for the whole session.
     *
     * @param assign {@code false} to only read an existing label
     * @return the label, or {@code null} if the entity is only counted in the aggregated counters
     */
    @Nullable
    private static String labelFor(LivingEntity entity, boolean player, boolean assign) {
        String label = labels.get(entity.getUUID());
        if (label != null || !assign) return label;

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
