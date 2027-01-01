package net.nuclearteam.createnuclear.content.radiation.capability;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.nuclearteam.createnuclear.*;
import net.nuclearteam.createnuclear.CNTags.CNEntityTags;
import net.nuclearteam.createnuclear.api.radiation.IContagionOrigin;
import net.nuclearteam.createnuclear.api.radiation.IRadiationSource;
import net.nuclearteam.createnuclear.api.radiation.RadiationRegistry;
import net.nuclearteam.createnuclear.content.radiation.BiomeRadiation;
import net.nuclearteam.createnuclear.content.radiation.EntityRadiationSource;
import net.nuclearteam.createnuclear.content.radiation.gas.RadiationGasExposure;
import net.nuclearteam.createnuclear.content.radiation.telemetry.ContagionTelemetry;
import net.nuclearteam.createnuclear.content.radiation.telemetry.RadiationTelemetry;
import net.nuclearteam.createnuclear.foundation.utility.ConfigValueResolver;
import net.nuclearteam.createnuclear.foundation.utility.InventoryHashUtil;
import net.nuclearteam.createnuclear.infrastructure.config.CNConfigs;
import net.nuclearteam.createnuclear.infrastructure.config.CRadiation;

import javax.annotation.Nullable;
import java.util.*;

/**
 * Radiation state of an entity ({@code RADIATION} attachment) and the radiation tick.
 * <p>
 * <b>Accumulation model</b>: every source is a <b>rate</b>, and the rates fill an
 * <b>accumulated dose</b>; the Radiation level follows that dose ({@link #getAmplifier}), not the instantaneous
 * exposure. Per tick:
 * <ul>
 *   <li><b>gain</b> = total rate × {@code gain_speed} / 20 × (1 − resistance). The accumulated dose is capped at
 *       {@code max_dose} (above the Radiation IV threshold, so even a weak source still reaches IV), which bounds
 *       the recovery time after a long stay in an irradiated area. The total rate adds up
 *       carried items ({@code item_rate_factor}), the biome ({@code biome_rate_factor}), the radiation gas and
 *       the contacts (uranium fluid, campfire, fan, pipe leak; see {@link #applyContactRate});</li>
 *   <li><b>contagion between entities</b>: every entity with a dose is a source ({@link EntityRadiationSource}:
 *       strength and range grow with its level, proximity curve of the gas). Also a rate, but its gain stops at
 *       {@code contagion_coefficient × dose of the carrier} (see {@link #applyEntityContagion}), so that a group
 *       of irradiated mobs cannot feed each other forever;</li>
 *   <li><b>decay</b> when the gain is zero: nothing is lost during {@code decay_delay} seconds after the last
 *       gain, then {@code decay_per_second} per second down to 0;</li>
 *   <li><b>dose packets</b> for one-off intakes ({@link #addDosePacket}): Radiation potions, yellowcake and
 *       {@code /effect} are converted into a packet instead of applying the effect directly
 *       ({@link #onEffectApplicable}).</li>
 * </ul>
 * Resistance ({@code IRRADIATED_RESISTANCE}, anti-radiation suit, iodine) slows the gain ({@code × (1 − resistance)},
 * 1 = no gain) and reduces the damage the same way ({@code RadiationEffect}), even when already irradiated.
 * At resistance 1 the effect is not applied at all (no damage, no slowness): the dose is kept and decays normally,
 * and the effect comes back if the protection is removed before the dose reaches 0. Only immune entities
 * ({@link #isImmune}) skip the tick entirely.
 * <p>
 * The mod's mutants (tag {@code createnuclear:irradiated_immune}) are <b>adapted</b>, not immune: they accumulate
 * dose and emit like any irradiated entity, but never get the effect (no damage, no slowness).
 */
@EventBusSubscriber(modid = CreateNuclear.MOD_ID)
public class RadiationCapability {
    /** How long a contact rate lasts after the last call: covers the slowest caller (pipe leak, every 5 ticks). */
    public static final int CONTACT_HOLD_TICKS = 10;
    /** Duration counted for an infinite effect ({@code /effect ... infinite}) when converting it into a dose packet. */
    private static final int INFINITE_EFFECT_SECONDS = 60;

    public static final Codec<RadiationCapability> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.DOUBLE.optionalFieldOf("radiation", 0D).forGetter(RadiationCapability::getRadiation),
        Codec.LONG.optionalFieldOf("hash", 0L).forGetter(RadiationCapability::getInventoryHash),
        ResourceLocation.CODEC.optionalFieldOf("lastBiome").forGetter(c -> Optional.ofNullable(c.getLastBiomeLocation())),
        Codec.DOUBLE.optionalFieldOf("dose", 0D).forGetter(RadiationCapability::getDose),
        Codec.INT.optionalFieldOf("decayDelay", 0).forGetter(RadiationCapability::getDecayDelay),
        Codec.DOUBLE.optionalFieldOf("contactRate", 0D).forGetter(RadiationCapability::getContactRate),
        Codec.INT.optionalFieldOf("contactTicks", 0).forGetter(RadiationCapability::getContactTicks)
        // Contagion from entities is not saved: it is rebuilt by the carriers within one emission interval.
    ).apply(i, RadiationCapability::create));

    /**
     * Synced to the holder and to the players tracking it: only what the client uses (accumulated dose for a
     * future HUD or API, item radiation, Geiger reading).
     */
    public static final StreamCodec<RegistryFriendlyByteBuf, RadiationCapability> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.DOUBLE, RadiationCapability::getDose,
        ByteBufCodecs.VAR_INT, RadiationCapability::getDecayDelay,
        ByteBufCodecs.DOUBLE, RadiationCapability::getRadiation,
        ByteBufCodecs.FLOAT, RadiationCapability::getGeigerExposure,
        RadiationCapability::createSynced
    );

    /** Raw radiation of the carried items (registry values, before {@code item_rate_factor}). Cached for players. */
    private double radiation;
    private long inventoryHash;
    private ResourceLocation lastBiomeLocation;
    /** Accumulated dose: the Radiation level follows it. No cap. */
    private double dose;
    /** Ticks left before the dose starts decreasing; reset to {@code decay_delay} on every gain. */
    private int decayDelay;
    /** Rate of the current contact source (uranium fluid, campfire, fan, pipe leak), while {@link #contactTicks} > 0. */
    private double contactRate;
    private int contactTicks;
    /**
     * Contagion from entities, per emission window ({@link EntityRadiationSource#EMISSION_INTERVAL} ticks): every
     * carrier emits once per window. The contributions of the current window are combined in {@code pending*}; at
     * the next window they become the completed values. The rate used is {@code max(completed, pending)}: no lag
     * when it rises, one window when it drops (a carrier that left). Not saved.
     */
    private double entityRate;
    /** Dose above which the contagion from entities no longer adds anything (see {@link #applyEntityContagion}). */
    private double entityCap;
    private double pendingEntityRate;
    private double pendingEntityCap;
    private long entityWindow = Long.MIN_VALUE;

    // Debug only ("/cn radiation info rate source"): kept by the tick and the sources, never saved nor synced.
    /**
     * Carrier whose cap is {@link #entityCap} (completed window) / {@link #pendingEntityCap} (current window): the
     * most irradiated one, the one that sets the cap. Rolled with the window in {@link #rollEntityWindow}.
     */
    @Nullable
    private UUID entityCarrier;
    @Nullable
    private UUID pendingEntityCarrier;
    /** Origin of {@link #contactRate}: the contact with the strongest rate. {@code null} after a reload, until the next contact. */
    @Nullable
    private IContagionOrigin contactOrigin;
    /** Total rate of the last tick (items, place, gas, contact, entities), before resistance and before the contagion cap. */
    private double lastTotalRate;
    /** Dose change of the last tick: gain, decay, or 0 (decay delay, {@code max_dose} reached). Dose packets excluded. */
    private double lastDoseChange;

    /**
     * Exposure read by the Geiger counter, 0..100 %. Computed by {@code GeigerExposure} on the server and
     * synced to the client, which plays the clicks. Not saved: recomputed every tick.
     */
    private float geigerExposure;

    public double getRadiation() { return this.radiation; }
    public void setRadiation(double value) { this.radiation = value; }

    public long getInventoryHash() { return this.inventoryHash; }
    public void setInventoryHash(long hash) { this.inventoryHash = hash; }

    public ResourceLocation getLastBiomeLocation() { return this.lastBiomeLocation; }
    public void setLastBiomeLocation(ResourceLocation location) { this.lastBiomeLocation = location; }

    public double getDose() { return this.dose; }
    public void setDose(double dose) { this.dose = Math.max(0, dose); }

    public int getDecayDelay() { return this.decayDelay; }
    public void setDecayDelay(int ticks) { this.decayDelay = Math.max(0, ticks); }

    public double getContactRate() { return this.contactRate; }
    public int getContactTicks() { return this.contactTicks; }

    /** Contagion rate currently received from irradiated entities (see {@link #entityRate}). */
    public double getEntityRate() { return Math.max(this.entityRate, this.pendingEntityRate); }
    /** Cap of the contagion currently received (see {@link #applyEntityContagion}). */
    public double getEntityCap() { return Math.max(this.entityCap, this.pendingEntityCap); }

    /**
     * @return UUID of the carrier that sets {@link #getEntityCap}: the one of the window whose cap is used,
     *         {@code null} without contagion. Resolve it with {@code ServerLevel.getEntity(UUID)} (may be unloaded).
     */
    @Nullable
    public UUID getEntityCarrier() {
        return this.pendingEntityCap >= this.entityCap ? this.pendingEntityCarrier : this.entityCarrier;
    }

    /**
     * @return origin of the last strongest contact ({@link #getContactRate}), {@code null} if unknown. May come from
     *         another mod: compare with {@link IContagionOrigin#id()}
     */
    @Nullable
    public IContagionOrigin getContactOrigin() { return this.contactOrigin; }

    /** @return total rate of the last tick, before resistance (see {@link #lastTotalRate}) */
    public double getLastTotalRate() { return this.lastTotalRate; }

    /** @return dose change per second at the pace of the last tick: positive when rising, negative when decaying */
    public double getDosePerSecond() { return this.lastDoseChange * 20; }

    /** Moves to the emission window of {@code gameTime}: the pending contributions become the completed ones. */
    private void rollEntityWindow(long gameTime) {
        long window = Math.floorDiv(gameTime, EntityRadiationSource.EMISSION_INTERVAL);
        if (window == this.entityWindow) return;
        boolean next = this.entityWindow != Long.MIN_VALUE && window == this.entityWindow + 1;
        this.entityRate = next ? this.pendingEntityRate : 0;
        this.entityCap = next ? this.pendingEntityCap : 0;
        this.pendingEntityRate = 0;
        this.pendingEntityCap = 0;
        this.entityCarrier = next ? this.pendingEntityCarrier : null;
        this.pendingEntityCarrier = null;
        this.entityWindow = window;
    }

    public float getGeigerExposure() { return this.geigerExposure; }
    public void setGeigerExposure(float exposure) { this.geigerExposure = exposure; }

    private static RadiationCapability create(double radiation, long hash, Optional<ResourceLocation> lastBiome, double dose, int decayDelay,
                                              double contactRate, int contactTicks) {
        RadiationCapability cap = new RadiationCapability();
        cap.radiation = radiation;
        cap.inventoryHash = hash;
        cap.lastBiomeLocation = lastBiome.orElse(null);
        cap.setDose(dose);
        cap.setDecayDelay(decayDelay);
        cap.contactRate = contactRate;
        cap.contactTicks = contactTicks;
        return cap;
    }

    private static RadiationCapability createSynced(double dose, int decayDelay, double radiation, float geigerExposure) {
        RadiationCapability cap = new RadiationCapability();
        cap.setDose(dose);
        cap.setDecayDelay(decayDelay);
        cap.radiation = radiation;
        cap.geigerExposure = geigerExposure;
        return cap;
    }

    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof LivingEntity living) {
            tickRadiation(living);
        }
    }

    // ------------------------------------------------------------------ sources

    /**
     * Contact source (uranium fluid, campfire, fan, pipe leak, or an origin from another mod): gives {@code rate} for
     * {@link #CONTACT_HOLD_TICKS} ticks. To be called every tick (or at least every {@link #CONTACT_HOLD_TICKS} ticks)
     * while the contact lasts. Several contacts at once: the strongest rate wins.
     *
     * @param origin where the contact comes from; only used by telemetry and the debug command
     */
    public static void applyContactRate(LivingEntity target, double rate, IContagionOrigin origin) {
        if (target.level().isClientSide) return;
        // Before getData: an entity that cannot gain any dose has nothing to store
        if (!canBeIrradiated(target)) return;

        RadiationCapability cap = target.getData(CNAttachmentTypes.RADIATION);
        boolean active = cap.contactTicks > 0;
        if (RadiationTelemetry.isRecording()) ContagionTelemetry.onContact(target, origin, rate);
        // Same rule as the rate: the strongest contact wins, a new contact after the hold replaces the old one
        if (!active || rate >= cap.contactRate) cap.contactOrigin = origin;
        cap.contactRate = active ? Math.max(cap.contactRate, rate) : rate;
        cap.contactTicks = CONTACT_HOLD_TICKS;
    }

    /**
     * Contagion from an irradiated entity ({@link EntityRadiationSource#emit}, once per emission window and per
     * carrier): {@code rate} is the carrier's contribution at the target's distance, walls on the way included.
     * The contributions of several
     * carriers are combined like the gas ({@code gas_overlap_mode}: max or sum).
     * <p>
     * The gain is <b>capped</b>: it stops once the target's dose reaches {@code contagion_coefficient × dose of the
     * carrier} (coefficient < 1). The chain then dies out by itself: A at dose D raises B to {@code k × D} at most,
     * B raises A to {@code k² × D < D} (no gain for A), and so on. With several carriers, the cap of the most
     * irradiated one applies (the highest, not the sum).
     *
     * @param carrier the irradiated entity passing it on
     * @param blocked sum of the blocking values crossed by the ray (see {@link EntityRadiationSource#blockingBetween}),
     *                already counted in {@code rate}: only passed on to the telemetry
     */
    public static void applyEntityContagion(LivingEntity target, double rate, LivingEntity carrier, double blocked) {
        if (target.level().isClientSide || rate <= 0) return;
        if (!canBeIrradiated(target)) return;

        double carrierDose = carrier.getExistingData(CNAttachmentTypes.RADIATION).map(RadiationCapability::getDose).orElse(0D);
        double cap = CNConfigs.server().radiation.contagionCoefficient.get() * carrierDose;
        if (cap <= 0) return;

        RadiationCapability data = target.getData(CNAttachmentTypes.RADIATION);
        data.rollEntityWindow(target.level().getGameTime());
        if (RadiationTelemetry.isRecording()) ContagionTelemetry.onEntityContagion(target, carrier, rate, carrierDose, cap, blocked);
        data.pendingEntityRate = CNConfigs.server().radiation.gasOverlapMode.get().combine(data.pendingEntityRate, rate);
        // Before the max below: the carrier is kept only if it raises the cap (the most irradiated carrier)
        if (cap > data.pendingEntityCap) data.pendingEntityCarrier = carrier.getUUID();
        data.pendingEntityCap = Math.max(data.pendingEntityCap, cap);
    }

    /**
     * One-off intake (Radiation potion, yellowcake, {@code /effect}, addons): adds {@code amount × (1 − resistance)}
     * to the accumulated dose at once, and restarts the decay delay.
     */
    public static void addDosePacket(LivingEntity target, double amount) {
        if (target.level().isClientSide || amount <= 0) return;
        if (!canBeIrradiated(target)) return;

        RadiationCapability cap = target.getData(CNAttachmentTypes.RADIATION);
        double gained = amount * (1.0 - getRadiationResistance(target));
        if (gained <= 0) return;
        double before = cap.dose;
        cap.setDose(Math.min(cap.dose + gained, maxDose()));
        cap.decayDelay = decayDelayTicks();
        if (RadiationTelemetry.isRecording()) RadiationTelemetry.onDosePacket(target, amount, gained, cap.dose - before, cap.dose);
    }

    /**
     * Radiation effect applied from outside (potion, yellowcake, {@code /effect}, another mod): converted into a
     * dose packet, and the effect itself is not applied (otherwise the next tick would remove or replace it, since
     * the level follows the accumulated dose). New dose = {@code max(dose, threshold of the effect's level)}
     * + {@code seconds × effect_dose_per_second} (resistance applied to the difference): the effect gives its level,
     * and its duration only adds a margin above it (how long the level lasts before decaying). The threshold is never
     * stacked: several potions, or a lingering cloud re-applying the effect every second, only add their margins.
     * Splash potions keep the vanilla rule: the duration, so the margin, shrinks with the distance to the impact.
     * <p>
     * Not {@code amplifier × duration}: vanilla-style potions halve the duration when the level doubles, so both
     * would give the same dose.
     * The effect applied by {@link #applyEffects} goes through untouched.
     */
    @SubscribeEvent
    public static void onEffectApplicable(MobEffectEvent.Applicable event) {
        if (applyingOwnEffect) return;
        MobEffectInstance instance = event.getEffectInstance();
        if (instance == null || instance.getEffect().value() != CNEffects.RADIATION.value()) return;
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) return;

        int seconds = instance.isInfiniteDuration() ? INFINITE_EFFECT_SECONDS : Math.max(1, instance.getDuration() / 20);
        // Raises the dose to the effect's level (if below), then adds the margin. Never adds the threshold on top of
        // an existing dose: repeated applications (several potions, a lingering cloud every second) would stack it.
        double current = entity.getExistingData(CNAttachmentTypes.RADIATION).map(RadiationCapability::getDose).orElse(0D);
        double target = Math.max(current, levelThreshold(instance.getAmplifier()))
                + seconds * CNConfigs.server().radiation.effectDosePerSecond.get();
        addDosePacket(entity, target - current);
        event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
    }

    /**
     * Accumulated dose from which an effect amplifier applies: {@code radiation_level_0} (no-effect threshold) for
     * Radiation I, then {@code radiation_level_1..3}. Assumes the default {@code amplifier_level_N = N} mapping.
     * For Radiation I, the margin added on top ({@code effect_dose_per_second}) is what puts the dose above the
     * threshold: with a margin of 0, the dose stays on it and gives no effect.
     */
    private static double levelThreshold(int amplifier) {
        CRadiation config = CNConfigs.server().radiation;
        if (amplifier <= 0) return config.radiationLevel0.get();
        if (amplifier == 1) return config.radiationLevel1.get();
        if (amplifier == 2) return config.radiationLevel2.get();
        return config.radiationLevel3.get();
    }

    // ------------------------------------------------------------------ tick

    public static void tickRadiation(LivingEntity entity) {
        Level level = entity.level();
        if (level.isClientSide) return;
        if (isImmune(entity)) {
            // Clean-up: an attachment left by an older version (armor stand) or before a blacklist change
            if (entity.hasData(CNAttachmentTypes.RADIATION)) {
                // Spectator, blacklist or radiation disabled: the dose is dropped, so its episodes end here
                if (RadiationTelemetry.isRecording()) RadiationTelemetry.onRemoved(entity, RadiationTelemetry.IMMUNE);
                entity.removeData(CNAttachmentTypes.RADIATION);
                entity.removeEffect(CNEffects.RADIATION);
            }
            return;
        }

        CRadiation config = CNConfigs.server().radiation;
        ResourceKey<Biome> biomeKey = level.getBiome(entity.blockPosition()).unwrapKey().orElse(null);
        double biomeRate = level instanceof ServerLevel server ? BiomeRadiation.getRate(server, entity.blockPosition(), biomeKey) : 0;
        double gasRate = getGasRate(entity, level);

        // getExistingData for mobs: getData would create and save an attachment on every living entity of the
        // world. A mob only gets one once something irradiates it.
        RadiationCapability cap;
        if (entity instanceof Player player) {
            cap = entity.getData(CNAttachmentTypes.RADIATION);
            long newHash = InventoryHashUtil.compute(player);
            if (newHash != cap.inventoryHash) {
                cap.inventoryHash = newHash;
                cap.radiation = Math.max(0, computeItemRadiation(player));
            }
        } else {
            double itemRaw = Math.max(0, computeItemRadiation(entity));
            cap = entity.getExistingData(CNAttachmentTypes.RADIATION).orElse(null);
            if (cap == null) {
                if (itemRaw + biomeRate + gasRate <= 0) return;
                cap = entity.getData(CNAttachmentTypes.RADIATION);
            }
            cap.radiation = itemRaw;
        }

        ResourceLocation biomeLoc = biomeKey != null ? biomeKey.location() : null;
        if (!Objects.equals(biomeLoc, cap.lastBiomeLocation)) cap.lastBiomeLocation = biomeLoc;

        double contactRate = cap.contactTicks > 0 ? cap.contactRate : 0;
        if (cap.contactTicks > 0) cap.contactTicks--;
        cap.rollEntityWindow(level.getGameTime());
        double entityRate = cap.getEntityRate();
        double entityCap = cap.getEntityCap();

        double itemRate = cap.radiation * config.itemRateFactor.get();
        double resistance = getRadiationResistance(entity);
        double gainPerRate = config.gainSpeed.get() / 20.0 * (1.0 - resistance);

        // Uncapped sources
        double gain = (itemRate + biomeRate + gasRate + contactRate) * gainPerRate;
        // Contagion between entities: stops at the cap, and never pushes the dose above it
        double entityGain = entityRate * gainPerRate;
        double headroom = entityCap - (cap.dose + gain);
        entityGain = headroom > 0 ? Math.min(entityGain, headroom) : 0;
        double total = gain + entityGain;

        // max_dose may have been lowered in the config since the dose was saved
        if (cap.dose > maxDose()) cap.setDose(maxDose());
        double doseBefore = cap.dose;

        if (total > 0) {
            cap.setDose(Math.min(cap.dose + total, maxDose()));
            cap.decayDelay = decayDelayTicks();
        } else if (cap.decayDelay > 0) {
            cap.decayDelay--;
        } else if (cap.dose > 0) {
            cap.setDose(cap.dose - config.decayPerSecond.get() / 20.0);
        }

        // Debug (/cn radiation info rate): read by the command instead of computing the tick a second time
        cap.lastTotalRate = itemRate + biomeRate + gasRate + contactRate + entityRate;
        cap.lastDoseChange = cap.dose - doseBefore;

        // The entity is a source as long as it has a dose, protected or adapted (see EntityRadiationSource)
        if (cap.dose > 0 && EntityRadiationSource.shouldEmit(entity)) {
            EntityRadiationSource.emit(entity, cap.dose);
        }

        // Computed once, shared by telemetry and the effect. Full protection (resistance 1) and mutants
        // (irradiated_immune): no effect at all, the dose stays and decays underneath.
        int amp = resistance >= 1.0 || isAdapted(entity) ? -1 : getAmplifier(cap.dose);

        // Telemetry: one field read outside a session. The previous level is read from the current
        // effect, before applyEffects replaces it.
        if (RadiationTelemetry.isRecording()) {
            MobEffectInstance current = entity.getEffect(CNEffects.RADIATION);
            int previousAmp = current != null ? current.getAmplifier() : -1;
            double uncappedEntityGain = entityRate * gainPerRate;
            // Gain actually added: max_dose may cut it
            double added = Math.max(0, cap.dose - doseBefore);
            double avoided = (itemRate + biomeRate + gasRate + contactRate + entityRate) * config.gainSpeed.get() / 20.0 * resistance;
            RadiationTelemetry.onExposure(entity, previousAmp, amp, new RadiationTelemetry.Exposure(
                itemRate, biomeRate, gasRate, contactRate, entityRate, entityCap, resistance,
                added, Math.min(entityGain, added), entityGain < uncappedEntityGain - 1e-9, avoided,
                doseBefore, cap.dose, maxDose(), cap.decayDelay));
        }

        applyEffects(entity, amp);

        if (entity instanceof Player player) player.syncData(CNAttachmentTypes.RADIATION);
    }

    private static double maxDose() {
        return CNConfigs.server().radiation.maxDose.get();
    }

    private static int decayDelayTicks() {
        return CNConfigs.server().radiation.decayDelay.get() * 20;
    }

    private static double computeItemRadiation(Player player) {
        double radiation = 0;
        for (ItemStack stack : player.getInventory().items) {
            radiation += getStackRadiation(stack, player);
        }
        for (ItemStack stack : player.getInventory().offhand) {
            radiation += getStackRadiation(stack, player);
        }
        return radiation;
    }

    private static double getStackRadiation(ItemStack stack, LivingEntity entity) {
        double radiation = 0;
        if (stack.getItem() instanceof IRadiationSource source) radiation += source.getRadiation(stack, entity);
        radiation += RadiationRegistry.getRadiation(stack, entity);
        return radiation;
    }

    private static double computeItemRadiation(LivingEntity entity) {
        double radiation = 0;
        for (ItemStack stack : entity.getArmorSlots()) {
            radiation += getStackRadiation(stack, entity);
        }
        radiation += getStackRadiation(entity.getMainHandItem(), entity);
        radiation += getStackRadiation(entity.getOffhandItem(), entity);
        return radiation;
    }

    // ------------------------------------------------------------------ immunity and resistance

    /**
     * Total immunity: the radiation tick is skipped entirely (no gain, no decay, no effect, no emission).
     * Everything that is not alive ({@link #isAlive}: armor stands), spectators, {@code entity_blacklist}, and every
     * entity when {@code enabled_item_radiation} (global switch) is off.
     * <p>
     * Not immune: a resistance of 1 (blocks the gain only) and the mutants ({@link #isAdapted}).
     */
    public static boolean isImmune(LivingEntity entity) {
        if (!isAlive(entity)) return true;
        if (entity.isSpectator()) return true;
        if (!CNConfigs.server().radiation.enabledItemRadiation.get()) return true;
        return getEntityBlacklist().contains(entity.getType());
    }

    /**
     * Only living beings carry radiation: players and mobs (animals, monsters, villagers, modded mobs).
     * Not the other {@link LivingEntity}s, such as armor stands. Paintings, item frames and dropped items are not
     * {@link LivingEntity}s at all, so they never reach the radiation code.
     */
    public static boolean isAlive(LivingEntity entity) {
        return entity instanceof Player || entity instanceof Mob;
    }

    /**
     * The mod's mutants (tag {@code createnuclear:irradiated_immune}, name kept for compatibility): they accumulate
     * dose and emit like any irradiated entity, but never get the Radiation effect (no damage, no slowness).
     */
    public static boolean isAdapted(LivingEntity entity) {
        return entity.getType().is(CNEntityTags.IRRADIATED_IMMUNE.tag);
    }

    /**
     * @return {@code true} if the entity can still gain dose: not immune, and resistance below 1
     */
    public static boolean canBeIrradiated(LivingEntity entity) {
        return !isImmune(entity) && getRadiationResistance(entity) < 1.0;
    }

    private static List<? extends String> cachedBlacklistSource;
    private static Set<EntityType<?>> cachedBlacklist = Set.of();

    private static Set<EntityType<?>> getEntityBlacklist() {
        List<? extends String> source = CNConfigs.server().radiation.configuredLists.getEntityBlackList();
        if (source != cachedBlacklistSource) {
            Set<EntityType<?>> resolved = new HashSet<>();
            // getOptional, not get: the entity type registry is defaulted, so get() returns minecraft:pig for
            // an unknown id. A typo would silently blacklist pigs instead of being logged by the resolver.
            ConfigValueResolver.loadValuesInSet(source, resolved, entry -> {
                ResourceLocation id = ResourceLocation.tryParse(entry);
                return id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
            });
            cachedBlacklist = resolved;
            cachedBlacklistSource = source;
        }
        return cachedBlacklist;
    }

    public static double getRadiationResistance(LivingEntity entity) {
        double resistance = 0d;
        AttributeInstance attribute = entity.getAttribute(CNAttributes.IRRADIATED_RESISTANCE);
        if (attribute != null) resistance += attribute.getValue();
        return Mth.clamp(resistance, 0.0, 1.0);
    }

    // ------------------------------------------------------------------ level and effect

    /**
     * Radiation effect amplifier for a given accumulated dose, following the configured thresholds
     * ({@code radiation_level_0..3} and {@code amplifier_level_0..3}).
     * <p>
     * Shared by {@link #tickRadiation} (then {@link #applyEffects}), the entity sources
     * ({@link EntityRadiationSource#level}) and the debug commands ({@code /cn radiation gas profile}), so they
     * always agree.
     * <p>
     * Levels: up to {@code radiation_level_0} included -> no effect (no-effect threshold, 0.5 by default; a dose of
     * 0 never gives an effect, even with the threshold at 0); above it -> {@code amplifier_level_0} (Radiation I);
     * from {@code radiation_level_1} -> {@code amplifier_level_1} (II); from {@code radiation_level_2} -> III; from {@code radiation_level_3} -> IV.
     *
     * @param dose accumulated dose
     * @return the amplifier to apply, or -1 if no effect should be applied
     */
    public static int getAmplifier(double dose) {
        CRadiation config = CNConfigs.server().radiation;
        if (dose <= config.radiationLevel0.get()) return -1;
        if (dose < config.radiationLevel1.get()) return config.amplifierLevel0.get();
        if (dose < config.radiationLevel2.get()) return config.amplifierLevel1.get();
        if (dose < config.radiationLevel3.get()) return config.amplifierLevel2.get();
        return config.amplifierLevel3.get();
    }

    /** Set while {@link #applyEffects} adds the effect, so that {@link #onEffectApplicable} lets it through. */
    private static boolean applyingOwnEffect;

    /**
     * Applies, refreshes or removes the Radiation effect.
     *
     * @param amp amplifier from {@link #getAmplifier}, -1 to remove the effect
     */
    private static void applyEffects(LivingEntity entity, int amp) {
        if (amp < 0) {
            entity.removeEffect(CNEffects.RADIATION);
            return;
        }

        MobEffectInstance current = entity.getEffect(CNEffects.RADIATION);

        if (current != null && current.getAmplifier() != amp) {
            entity.removeEffect(CNEffects.RADIATION);
            current = null;
        }

        if (current == null || current.getDuration() <= 40) {
            applyingOwnEffect = true;
            try {
                entity.addEffect(new MobEffectInstance(CNEffects.RADIATION, 100, amp, true, true));
            } finally {
                applyingOwnEffect = false;
            }
        }
    }

    /**
     * Gas rate received by the entity (see {@link RadiationGasExposure#getRate}), added to the other rates:
     * resistance and thresholds apply to it automatically.
     * <p>
     * Players are always affected; mobs too unless {@code gas_affects_mobs} is off.
     * The gas manager only exists on the server, hence the {@link ServerLevel} check.
     *
     * @return 0 if the entity is not affected, otherwise the gas rate before resistance
     */
    private static double getGasRate(LivingEntity entity, Level level) {
        if (!(level instanceof ServerLevel server)) return 0;
        // Players are always affected; mobs only if the config allows it
        if (!(entity instanceof Player) && !CNConfigs.server().radiation.gasAffectsMobs.get()) return 0;
        return RadiationGasExposure.getRate(server, entity);
    }

    @Override
    public String toString() {
        return "Radiation Capability: [" +
                "radiation: " + radiation +
                " dose: " + dose +
                " decayDelay: " + decayDelay +
                " contactRate: " + contactRate + " (" + contactTicks + " ticks)" +
                " entityRate: " + getEntityRate() + " cap " + getEntityCap() +
                " lastBiome: " + lastBiomeLocation +
                " geigerExposure: " + geigerExposure +
        "]";
    }
}
