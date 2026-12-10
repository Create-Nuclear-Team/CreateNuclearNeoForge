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
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.nuclearteam.createnuclear.*;
import net.nuclearteam.createnuclear.CNTags.CNEntityTags;
import net.nuclearteam.createnuclear.api.radiation.IRadiationSource;
import net.nuclearteam.createnuclear.api.radiation.RadiationRegistry;
import net.nuclearteam.createnuclear.content.radiation.ContagionOrigin;
import net.nuclearteam.createnuclear.content.radiation.gas.RadiationGasExposure;
import net.nuclearteam.createnuclear.content.radiation.telemetry.ContagionTelemetry;
import net.nuclearteam.createnuclear.content.radiation.telemetry.RadiationTelemetry;
import net.nuclearteam.createnuclear.foundation.utility.ConfigValueResolver;
import net.nuclearteam.createnuclear.foundation.utility.InventoryHashUtil;
import net.nuclearteam.createnuclear.infrastructure.config.CNConfigs;
import net.nuclearteam.createnuclear.infrastructure.config.CRadiation;

import javax.annotation.Nullable;
import java.util.*;

@EventBusSubscriber(modid = CreateNuclear.MOD_ID)
public class RadiationCapability {
   public static final Codec<RadiationCapability> CODEC = RecordCodecBuilder.create(i -> i.group(
       Codec.DOUBLE.optionalFieldOf("radiation", 0D).forGetter(RadiationCapability::getRadiation),
       Codec.LONG.optionalFieldOf("hash", 0L).forGetter(RadiationCapability::getInventoryHash),
       ResourceLocation.CODEC.optionalFieldOf("lastBiome").forGetter(c -> Optional.ofNullable(c.getLastBiomeLocation())),
       Codec.DOUBLE.optionalFieldOf("contagionDose", 0D).forGetter(RadiationCapability::getContagionDose),
       Codec.INT.optionalFieldOf("contagionTicks", 0).forGetter(RadiationCapability::getContagionTicks)
   ).apply(i, RadiationCapability::create));

   public static final StreamCodec<RegistryFriendlyByteBuf, RadiationCapability> STREAM_CODEC = StreamCodec.composite(
       ByteBufCodecs.DOUBLE, RadiationCapability::getRadiation,
       ByteBufCodecs.VAR_LONG, RadiationCapability::getInventoryHash,
       ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), c -> Optional.ofNullable(c.getLastBiomeLocation()),
       ByteBufCodecs.DOUBLE, RadiationCapability::getContagionDose,
       ByteBufCodecs.VAR_INT, RadiationCapability::getContagionTicks,
       ByteBufCodecs.FLOAT, RadiationCapability::getGeigerExposure,
       RadiationCapability::create
   );

    private double radiation;
    private long inventoryHash;
    private ResourceLocation lastBiomeLocation;
    private double contagionDose;
    private int contagionTicks;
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

    public double getContagionDose() { return this.contagionDose; }
    public void setContagionDose(double dose) { this.contagionDose = dose; }

    public int getContagionTicks() { return this.contagionTicks; }
    public void setContagionTicks(int ticks) { this.contagionTicks = ticks; }

    public float getGeigerExposure() { return this.geigerExposure; }
    public void setGeigerExposure(float exposure) { this.geigerExposure = exposure; }

    private static RadiationCapability create(double radiation, long hash, Optional<ResourceLocation> lastBiome, double contagionDose, int contagionTicks) {
        return create(radiation, hash, lastBiome, contagionDose, contagionTicks, 0F);
    }

    private static RadiationCapability create(double radiation, long hash, Optional<ResourceLocation> lastBiome, double contagionDose, int contagionTicks, float geigerExposure) {
        RadiationCapability cap = new RadiationCapability();
        cap.setRadiation(radiation);
        cap.setInventoryHash(hash);
        cap.setLastBiomeLocation(lastBiome.orElse(null));
        cap.setContagionDose(contagionDose);
        cap.setContagionTicks(contagionTicks);
        cap.setGeigerExposure(geigerExposure);

        return cap;
    }

    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof LivingEntity living) {
            tickRadiation(living);
        }
    }

    /**
     * Contagion from a block or fluid source (uranium fluid, campfire, fan, pipe leak).
     * Replaces any active contagion: dose and duration are not added up.
     */
    public static void applyContagion(LivingEntity target, double dose, int durationTicks, ContagionOrigin origin) {
        applyContagion(target, dose, durationTicks, origin, null);
    }

    /**
     * Contagion passed on by an irradiated entity ({@code RadiationEffect}).
     * Replaces any active contagion: dose and duration are not added up.
     *
     * @param carrier the irradiated entity passing it on
     */
    public static void applyContagion(LivingEntity target, double dose, int durationTicks, LivingEntity carrier) {
        applyContagion(target, dose, durationTicks, ContagionOrigin.ENTITY, carrier);
    }

    private static void applyContagion(LivingEntity target, double dose, int durationTicks, ContagionOrigin origin, @Nullable LivingEntity carrier) {
        // Same guard as tickRadiation, before getData: an entity that cannot be irradiated would keep the
        // contagion unused and frozen (its ticks only run down in tickRadiation), then receive it later
        // (armor removed, blacklist changed).
        if (!canBeIrradiated(target)) return;

        RadiationCapability cap = target.getData(CNAttachmentTypes.RADIATION);
        // Telemetry, server side only: the fan and the campfire also run on the client.
        // Read before overwriting, to tell a new contagion from a refresh.
        if (!target.level().isClientSide && RadiationTelemetry.isRecording()) {
            ContagionTelemetry.onContagion(target, carrier, origin, dose, durationTicks, cap.getContagionTicks() > 0);
        }
        cap.setContagionDose(dose);
        cap.setContagionTicks(durationTicks);
    }

    public static void tickRadiation(LivingEntity entity) {
        Level level = entity.level();
        if (level.isClientSide) return;

        // Checked before getData: getData creates and stores the attachment on first access, so
        // guarding first keeps immune/blacklisted entities from accumulating one every tick.
        if (!canBeIrradiated(entity)) return;

        RadiationCapability cap = entity.getData(CNAttachmentTypes.RADIATION);

        if (entity instanceof Player player) {
            long newHash = InventoryHashUtil.compute(player);
            if (newHash != cap.getInventoryHash()) {
                cap.setInventoryHash(newHash);
                cap.setRadiation(Math.max(0, computeItemRadiation(player)));
            }
            player.syncData(CNAttachmentTypes.RADIATION);
        } else {
            cap.setRadiation(Math.max(0, computeItemRadiation(entity)));
        }

        ResourceKey<Biome> biomeKey = level.getBiome(entity.blockPosition()).unwrapKey().orElse(null);
        ResourceLocation biomeLoc = biomeKey != null ? biomeKey.location() : null;
        if (!Objects.equals(biomeLoc, cap.getLastBiomeLocation())) {
            cap.setLastBiomeLocation(biomeLoc);
        }

        if (cap.getContagionTicks() > 0) {
            cap.setContagionTicks(cap.getContagionTicks() - 1);
        }

        double contagionDose = cap.getContagionTicks() > 0 ? cap.getContagionDose() : 0;
        double itemRadiation = cap.getRadiation();
        double biomeRadiation = getRawBiomeRadiation(biomeKey);
        double gasDose = getGasDose(entity, level);

        double totalRaw = itemRadiation + biomeRadiation + contagionDose + gasDose;
        double resistance = getRadiationResistance(entity);
        double totalRadiation = totalRaw * (1.0 - resistance);
        int amp = getAmplifier(totalRadiation); // computed once, shared by telemetry and the effect

        // Telemetry: one field read outside a session. The previous level is read from the current
        // effect, before applyEffects replaces it.
        if (RadiationTelemetry.isRecording()) {
            MobEffectInstance current = entity.getEffect(CNEffects.RADIATION);
            int previousAmp = current != null ? current.getAmplifier() : -1;
            RadiationTelemetry.onExposure(entity, previousAmp, amp, new RadiationTelemetry.Dose(itemRadiation, biomeRadiation, contagionDose, gasDose, resistance, totalRadiation));
        }

        applyEffects(entity, amp);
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

    private static double getRawBiomeRadiation(ResourceKey<Biome> biomeKey) {
        if (biomeKey == null) return 0;
        return RadiationRegistry.getRadiation(biomeKey, null);
    }

    public static boolean canBeIrradiated(LivingEntity entity) {
        if (entity.isSpectator()) return false;
        if (entity.getType().is(CNEntityTags.IRRADIATED_IMMUNE.tag)) return false;
        if (!CNConfigs.server().radiation.enabledItemRadiation.get()) return false;
        if (getEntityBlacklist().contains(entity.getType())) return false;
        return getRadiationResistance(entity) < 1.0;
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

    /**
     * Radiation effect amplifier for a given radiation value, following the configured thresholds
     * ({@code radiation_level_1..3} and {@code amplifier_level_0..3}).
     * <p>
     * Shared by {@link #tickRadiation} (then {@link #applyEffects}) and the debug command ({@code /cn radiationGas profile}),
     * so both always agree.
     * <p>
     * Levels: above 0 -> {@code amplifier_level_0} (Radiation I); from {@code radiation_level_1} ->
     * {@code amplifier_level_1} (II); from {@code radiation_level_2} -> III; from {@code radiation_level_3} -> IV.
     * <p>
     * Note: any value above 0 applies an effect, even a tiny one (e.g. the edge of a gas cloud).
     * Whether a "no effect" zone is needed is a balancing question (task 3).
     *
     * @param radiation total radiation, after resistance
     * @return the amplifier to apply, or -1 if no effect should be applied
     */
    public static int getAmplifier(double radiation) {
        if (radiation <= 0) return -1;

        CRadiation config = CNConfigs.server().radiation;
        if (radiation < config.radiationLevel1.get()) return config.amplifierLevel0.get();
        if (radiation < config.radiationLevel2.get()) return config.amplifierLevel1.get();
        if (radiation < config.radiationLevel3.get()) return config.amplifierLevel2.get();
        return config.amplifierLevel3.get();
    }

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
            entity.addEffect(new MobEffectInstance(CNEffects.RADIATION, 100, amp, true, true));
        }
    }

    /**
     * Dose received from the radioactive gas (see {@link RadiationGasExposure}), added to {@code totalRaw}
     * like items, biome and contagion: resistance and config thresholds apply to it automatically.
     * <p>
     * Players are always affected; mobs too unless {@code gas_affects_mobs} is off.
     * The gas manager only exists on the server, hence the {@link ServerLevel} check.
     * <p>
     * Exclusions handled upstream by {@link #canBeIrradiated} (gas and every other source alike):
     * the {@code createnuclear:irradiated_immune} entity tag for specific mobs, and {@code entity_blacklist}.
     * It also returns false when {@code enabled_item_radiation} is off, so that option disables the gas
     * too (it acts as the global radiation switch).
     *
     * @return 0 if the entity is not affected, otherwise the gas dose before resistance
     */
    private static double getGasDose(LivingEntity entity, Level level) {
        if (!(level instanceof ServerLevel server)) return 0;
        // Players are always affected; mobs only if the config allows it
        if (!(entity instanceof Player) && !CNConfigs.server().radiation.gasAffectsMobs.get()) return 0;
        return RadiationGasExposure.getDose(server, entity);
    }

    @Override
    public String toString() {
        return "Radiation Capability: [" +
                "radiation: " + getRadiation() +
                " hash: " + getInventoryHash() +
                " lastBiome: " + getLastBiomeLocation() +
                " contagionDose: " + getContagionDose() +
                " contagionTicks: " + getContagionTicks() +
                " geigerExposure: " + getGeigerExposure() +
        "]";
    }
}
