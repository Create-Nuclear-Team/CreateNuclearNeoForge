package net.nuclearteam.createnuclear.infrastructure.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.createmod.catnip.lang.LangBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.nuclearteam.createnuclear.CNAttachmentTypes;
import net.nuclearteam.createnuclear.CNEffects;
import net.nuclearteam.createnuclear.api.radiation.IContagionOrigin;
import net.nuclearteam.createnuclear.api.radiation.RadiationRegistry;
import net.nuclearteam.createnuclear.content.radiation.BiomeRadiation;
import net.nuclearteam.createnuclear.content.radiation.EntityRadiationSource;
import net.nuclearteam.createnuclear.content.radiation.capability.RadiationCapability;
import net.nuclearteam.createnuclear.content.radiation.gas.RadiationGasExposure;
import net.nuclearteam.createnuclear.foundation.utility.CreateNuclearLang;
import net.nuclearteam.createnuclear.infrastructure.config.CNConfigs;
import net.nuclearteam.createnuclear.infrastructure.config.CRadiation;
import net.nuclearteam.createnuclear.infrastructure.worldgen.biome.IrradiatedZone;
import net.nuclearteam.createnuclear.infrastructure.worldgen.biome.PersistentIrradiatedZones;

import javax.annotation.Nullable;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

/**
 * Debug: {@code /cn radiation info <targets> [options...]} shows the radiation data of each target, to find which
 * entity contaminates a player (for example {@code @e[distance=..12]}).
 * <p>
 * Without option, the display is minimal: name, position and dimension, accumulated dose and Radiation level
 * ("no data" for an entity that was never irradiated). Options, after the targets, in any order and combinable
 * (see {@link InfoOption}):
 * <ul>
 *   <li>{@code irradiated}: only the targets with a dose above 0, which are also the ones that emit (the emission
 *       level comes from the dose);</li>
 *   <li>{@code rate}: rate of each source (gas, place, items, contact, entities), total rate and dose change per
 *       second, trend (time to the next level, or to 0) and delay before decay;</li>
 *   <li>{@code source}: received contagion (rate and cap) and the carrier that sets the cap, last contact (origin,
 *       rate and ticks left), emission as an entity source (strength and range);</li>
 *   <li>{@code effect}: resistance and protection state (immune, adapted, invulnerable, affected by potions), effect
 *       actually applied and damage per hit (or why there is none);</li>
 *   <li>{@code place}: irradiated chunk, explosion zones acting here (rate behind the walls, without walls, and
 *       blocking crossed), biome value, last biome;</li>
 *   <li>{@code all}: every detail above, without the filter.</li>
 * </ul>
 * The details only apply to living entities: a painting or a dropped item only shows its position and "no data".
 * {@code rate}, {@code effect} and {@code place} are shown even without radiation data, so a mob reached by the gas,
 * the biome or an explosion zone does not show only zeros; {@code source} needs radiation data.
 * <p>
 * Also reachable under the old name {@code /cn radiationInfo} (alias, see {@link CNCommands}).
 */
public class RadiationInfoCommand {
    private static final String TARGETS = "targets";
    private static final String OPTIONS = "options";

    /**
     * Words accepted after the targets. {@link #IRRADIATED} filters the targets, {@link #ALL} expands into
     * {@link #ALL_DETAILS}, the others each add a group of lines.
     */
    enum InfoOption {
        IRRADIATED, RATE, SOURCE, EFFECT, PLACE, ALL;

        /** Word typed in the command: the lower-case name. */
        final String id = name().toLowerCase(Locale.ROOT);

        /** @return the option typed as {@code id}, {@code null} if unknown */
        @Nullable
        static InfoOption byId(String id) {
            for (InfoOption option : values()) {
                if (option.id.equals(id)) return option;
            }
            return null;
        }
    }

    /** Groups added by {@code all}: every detail, but not the {@code irradiated} filter. */
    private static final EnumSet<InfoOption> ALL_DETAILS = EnumSet.of(InfoOption.RATE, InfoOption.SOURCE, InfoOption.EFFECT, InfoOption.PLACE);
    /** Listed in the error message of an unknown option. */
    private static final String VALID_IDS = Arrays.stream(InfoOption.values())
            .map(option -> option.id)
            .collect(Collectors.joining(", "));
    private static final DynamicCommandExceptionType UNKNOWN_OPTION = new DynamicCommandExceptionType(
            option -> CreateNuclearLang.translateDirect("command.radiation.info.unknown.option", option, VALID_IDS)
    );

    /**
     * @param literal name of the command node: {@code "info"} under {@code /cn radiation} ({@link RadiationCommand}),
     *                or {@code "radiationInfo"} for the old alias
     */
    public static ArgumentBuilder<CommandSourceStack, ?> register(String literal) {
        return Commands.literal(literal)
            .requires(cs -> cs.hasPermission(2)) // admins only
            .then(Commands
                .argument(TARGETS, EntityArgument.entities())
                .executes(ctx -> runInfos(ctx, EnumSet.noneOf(InfoOption.class)))
                // Options after the targets, read as one greedy string: Brigadier cannot chain optional literals
                // in any order without declaring every combination. "executes" must stay inside this then(...),
                // otherwise it replaces the one of the "targets" argument and the options are always required
                .then(Commands.argument(OPTIONS, StringArgumentType.greedyString())
                        .suggests(RadiationInfoCommand::suggestOptions)
                    .executes(ctx -> runInfos(ctx, parseOptions(StringArgumentType.getString(ctx, OPTIONS)))))
            )
        ;
    }

    /**
     * @param text words typed after the targets, separated by spaces, case ignored; repeated words are harmless
     * @return the chosen options, {@code all} already expanded into {@link #ALL_DETAILS}
     * @throws CommandSyntaxException on an unknown word ({@link #UNKNOWN_OPTION}, with the list of valid ones)
     */
    private static EnumSet<InfoOption> parseOptions(String text) throws CommandSyntaxException {
        EnumSet<InfoOption> options = EnumSet.noneOf(InfoOption.class);
        for (String word : text.trim().split("\\s+")) {
            if (word.isEmpty()) continue;
            InfoOption option = InfoOption.byId(word.toLowerCase(Locale.ROOT));
            if (option == null) throw UNKNOWN_OPTION.create(word);
            if (option == InfoOption.ALL) options.addAll(ALL_DETAILS);
            else options.add(option);
        }
        return options;
    }

    /**
     * Suggests the options for the word being typed (the last one), skipping those already typed before it.
     */
    private static CompletableFuture<Suggestions> suggestOptions(CommandContext<CommandSourceStack> ctx, SuggestionsBuilder builder) {
        String remaining = builder.getRemaining().toLowerCase(Locale.ROOT);
        // Start of the last word: the suggestions replace only this word, not the whole options string
        int start = remaining.lastIndexOf(' ') + 1;
        String typed = remaining.substring(start);
        Set<String> used = new HashSet<>(Arrays.asList(remaining.substring(0, start).trim().split("\\s+")));

        SuggestionsBuilder word = builder.createOffset(builder.getStart() + start);
        for (InfoOption option : InfoOption.values()) {
            if (!used.contains(option.id) && option.id.startsWith(typed)) word.suggest(option.id);
        }
        return word.buildFuture();
    }

    /**
     * Sends one message per shown target.
     *
     * @param options chosen options; with {@code irradiated}, the targets without radiation data or with a dose of 0
     *                are skipped, and a message says so if none is left
     */
    private static int runInfos(CommandContext<CommandSourceStack> ctx, EnumSet<InfoOption> options) throws CommandSyntaxException {
        final int COUNT_CHARACTER = 40;
        Collection<? extends Entity> targets = EntityArgument.getEntities(ctx, TARGETS);
        boolean irradiatedOnly = options.contains(InfoOption.IRRADIATED);
        int shown = 0;

        for (Entity target : targets) {
            RadiationCapability cap = target.getExistingData(CNAttachmentTypes.RADIATION).orElse(null);
            if (irradiatedOnly && (cap == null || cap.getDose() <= 0)) continue;
            shown++;

            // Coordinates passed as int to a %s placeholder: displayed correctly (the translation has no %d)
            BlockPos pos = target.blockPosition();
            LangBuilder builder = CreateNuclearLang.builder()
                    .add(Component.literal("=".repeat(COUNT_CHARACTER)))
                    .newLine()
                    .add(CreateNuclearLang.translate("command.radiation.info.entity", target.getDisplayName()))
                    .newLine()
                    .add(CreateNuclearLang.translate("command.radiation.info.position", pos.getX(), pos.getY(), pos.getZ(),
                            target.level().dimension().location().toString()))
                    .newLine();

            if (cap == null) {
                builder.add(CreateNuclearLang.translate("command.radiation.info.no.data")).newLine();
            } else {
                int amp = RadiationCapability.getAmplifier(cap.getDose());
                builder
                        .add(CreateNuclearLang.translate("command.radiation.info.dose", format(cap.getDose()),
                                amp < 0 ? "-" : "Radiation " + (amp + 1)))
                        .newLine();
            }

            // Details for living entities only. "source" reads stored data, so it needs radiation data; "rate",
            // "effect" and "place" are computed now, so they are shown even without it.
            if (target instanceof LivingEntity living && target.level() instanceof ServerLevel level) {
                if (options.contains(InfoOption.RATE)) addRates(builder, level, living, pos, cap);
                if (options.contains(InfoOption.SOURCE) && cap != null) addSource(builder, level, cap);
                if (options.contains(InfoOption.EFFECT)) addEffect(builder, living, cap);
                if (options.contains(InfoOption.PLACE)) addPlace(builder, level, living, pos, cap);
            }

            MutableComponent component = builder
                    .add(Component.literal("=".repeat(COUNT_CHARACTER)))
                    .component();

            ctx.getSource().sendSuccess(() -> component, false);
        }

        // Without this message, a filter that keeps nothing would print nothing at all
        if (irradiatedOnly && shown == 0) {
            int total = targets.size();
            ctx.getSource().sendSuccess(() -> CreateNuclearLang.translateDirect("command.radiation.info.none.irradiated", total), false);
        }

        return Command.SINGLE_SUCCESS;
    }

    /**
     * {@code rate}: rate of each source, read like {@code tickRadiation} (place rate behind the walls, from the centre
     * of the bounding box, see {@link BiomeRadiation#getRate}; gas rate = max of feet / eyes; items ×
     * {@code item_rate_factor}; contact only while it is still active), then, with radiation data, the total rate and
     * dose change kept by the last tick, the trend ({@link #addTrend}) and the delay before decay.
     *
     * @param cap {@code null} without radiation data: items, contact and entities are then 0, no total, trend or
     *            decay line
     */
    private static void addRates(LangBuilder builder, ServerLevel level, LivingEntity living, BlockPos pos, @Nullable RadiationCapability cap) {
        ResourceKey<Biome> biomeKey = level.getBiome(pos).unwrapKey().orElse(null);
        double itemRate = cap != null ? cap.getRadiation() * CNConfigs.server().radiation.itemRateFactor.get() : 0;
        double contactRate = cap != null && cap.getContactTicks() > 0 ? cap.getContactRate() : 0;
        double entityRate = cap != null ? cap.getEntityRate() : 0;
        builder
                .add(CreateNuclearLang.translate("command.radiation.info.rates",
                        format(RadiationGasExposure.getRate(level, living)),
                        format(BiomeRadiation.getRate(level, living, biomeKey)),
                        format(itemRate), format(contactRate), format(entityRate)))
                .newLine();
        if (cap != null) {
            builder
                .add(CreateNuclearLang.translate("command.radiation.info.total", format(cap.getLastTotalRate()), formatSigned(cap.getDosePerSecond())))
                .newLine();
            addTrend(builder, cap);
            builder.add(CreateNuclearLang.translate("command.radiation.info.decay", format(cap.getDecayDelay() / 20.0))).newLine();
        }
    }

    /**
     * Where the dose goes at the pace of the last tick ({@link RadiationCapability#getDosePerSecond}):
     * <ul>
     *   <li>rising: next threshold ({@code radiation_level_0..3}, then {@code max_dose}) and time to reach it;</li>
     *   <li>decaying: time to 0 at {@code decay_per_second};</li>
     *   <li>at {@code max_dose} with a rate: the gain is cut, the dose stays;</li>
     *   <li>otherwise (decay delay, or contagion stopped at its cap): time before the decay starts, then to 0.</li>
     * </ul>
     * Nothing at dose 0. Thresholds named for the default {@code amplifier_level_N = N} mapping.
     */
    private static void addTrend(LangBuilder builder, RadiationCapability cap) {
        CRadiation config = CNConfigs.server().radiation;
        double dose = cap.getDose();
        double perSecond = cap.getDosePerSecond();
        double decay = config.decayPerSecond.get();

        if (perSecond > 0) {
            double next;
            String name;
            if (dose <= config.radiationLevel0.get()) { next = config.radiationLevel0.get(); name = "Radiation 1"; }
            else if (dose < config.radiationLevel1.get()) { next = config.radiationLevel1.get(); name = "Radiation 2"; }
            else if (dose < config.radiationLevel2.get()) { next = config.radiationLevel2.get(); name = "Radiation 3"; }
            else if (dose < config.radiationLevel3.get()) { next = config.radiationLevel3.get(); name = "Radiation 4"; }
            else { next = config.maxDose.get(); name = "max dose"; }
            builder.add(CreateNuclearLang.translate("command.radiation.info.trend.rising", name, time(next - dose, perSecond))).newLine();
        } else if (dose <= 0) {
            return;
        } else if (perSecond < 0) {
            builder.add(CreateNuclearLang.translate("command.radiation.info.trend.decaying", time(dose, decay))).newLine();
        } else if (cap.getLastTotalRate() > 0 && dose >= config.maxDose.get()) {
            builder.add(CreateNuclearLang.translate("command.radiation.info.trend.max")).newLine();
        } else {
            double delay = cap.getDecayDelay() / 20.0;
            String toZero = decay > 0 ? format(delay + dose / decay) : "never";
            builder.add(CreateNuclearLang.translate("command.radiation.info.trend.holding", format(delay), toZero)).newLine();
        }
    }

    /**
     * {@code source}: what contaminates the entity and what it emits as an entity source:
     * <ul>
     *   <li>received contagion (rate and cap) and the carrier that sets the cap: name and position, "none" without
     *       contagion, "not loaded" if the carrier is in another dimension or an unloaded chunk;</li>
     *   <li>last contact: origin id ({@code createnuclear:campfire}, or the id of another mod's origin; "-" if
     *       unknown, e.g. just after a reload), rate and ticks left;</li>
     *   <li>emission: strength and range of its level.</li>
     * </ul>
     *
     * @param level level of the target, where the carrier is looked for
     */
    private static void addSource(LangBuilder builder, ServerLevel level, RadiationCapability cap) {
        builder
                .add(CreateNuclearLang.translate("command.radiation.info.entity.contagion", format(cap.getEntityRate()),
                        format(cap.getEntityCap())))
                .newLine();

        UUID carrierId = cap.getEntityCarrier();
        Entity carrier = carrierId != null ? level.getEntity(carrierId) : null;
        if (carrierId == null) {
            builder.add(CreateNuclearLang.translate("command.radiation.info.carrier.none")).newLine();
        } else if (carrier == null) {
            builder.add(CreateNuclearLang.translate("command.radiation.info.carrier.unloaded")).newLine();
        } else {
            BlockPos pos = carrier.blockPosition();
            builder.add(CreateNuclearLang.translate("command.radiation.info.carrier", carrier.getDisplayName(),
                    pos.getX(), pos.getY(), pos.getZ())).newLine();
        }

        IContagionOrigin origin = cap.getContactOrigin();
        int sourceLevel = EntityRadiationSource.level(cap.getDose());
        builder
                // String, not the ResourceLocation: translation arguments must be a string, a number or a component
                .add(CreateNuclearLang.translate("command.radiation.info.contact", origin != null ? origin.id().toString() : "-",
                        format(cap.getContactRate()), cap.getContactTicks()))
                .newLine()
                .add(CreateNuclearLang.translate("command.radiation.info.emission",
                        format(EntityRadiationSource.strength(sourceLevel)), format(EntityRadiationSource.range(sourceLevel))))
                .newLine();
    }

    /**
     * {@code effect}: resistance and protection state, then the Radiation effect actually applied (level, time left)
     * with the damage per hit, every 10 ticks ({@code RadiationEffect}): requested {@code 2^amplifier}, and after
     * resistance. Armor points and Protection do not apply to this damage ({@code bypasses_armor},
     * {@code bypasses_enchantments}); the Resistance effect is applied later by {@code hurt}, not counted here.
     * Without effect, the reason: no dose, adapted (mutant), full resistance, below the no-effect threshold
     * ({@code radiation_level_0}), or not applied yet (next tick).
     *
     * @param cap {@code null} without radiation data (reason "no dose")
     */
    private static void addEffect(LangBuilder builder, LivingEntity living, @Nullable RadiationCapability cap) {
        double resistance = RadiationCapability.getRadiationResistance(living);
        builder
            .add(CreateNuclearLang.translate("command.radiation.info.resistance", format(resistance)))
            .newLine()
            .add(CreateNuclearLang.translate("command.radiation.info.protection",
                String.valueOf(RadiationCapability.isImmune(living)),
                String.valueOf(RadiationCapability.isAdapted(living)),
                String.valueOf(living.isInvulnerable()),
                String.valueOf(living.isAffectedByPotions())))
            .newLine();

        MobEffectInstance effect = living.getEffect(CNEffects.RADIATION);
        if (effect != null) {
            int amp = effect.getAmplifier();
            float requested = 1 << amp;
            builder
                .add(CreateNuclearLang.translate("command.radiation.info.effect.applied", amp + 1,
                    effect.isInfiniteDuration() ? "infinite" : format(effect.getDuration() / 20.0)))
                .newLine()
                .add(CreateNuclearLang.translate("command.radiation.info.damage",
                    format(requested * (1.0 - resistance)), format(requested)))
                .newLine();
        } else {
            String reason;
            if (cap == null || cap.getDose() <= 0) reason = "no dose";
            else if (RadiationCapability.isAdapted(living)) reason = "adapted";
            else if (resistance >= 1.0) reason = "full resistance";
            // Same rule as RadiationCapability.getAmplifier: a dose up to radiation_level_0 gives no effect
            else if (cap.getDose() <= CNConfigs.server().radiation.radiationLevel0.get()) reason = "below threshold";
            else reason = "not applied yet";
            builder.add(CreateNuclearLang.translate("command.radiation.info.effect.none", reason)).newLine();
        }
    }

    /**
     * {@code place}: where the place rate comes from, at the position of the target:
     * <ul>
     *   <li>whether the chunk is registered as irradiated, and the number of zones of the dimension;</li>
     *   <li>each zone acting here ({@link PersistentIrradiatedZones#exposuresAt}, from the centre of the bounding box):
     *       centre, radius, strength, horizontal distance, rate behind the walls, rate without walls, blocking crossed
     *       on the line to the centre, and age. A zone fully blocked by the walls is still listed, with a rate of 0.
     *       The combined rate ({@code max} / {@code sum}) is the one of {@code rate};</li>
     *   <li>the biome: raw value and rate ({@code × biome_rate_factor}), used only outside a zone;</li>
     *   <li>with radiation data, the last biome where the radiation tick ran.</li>
     * </ul>
     *
     * @param cap {@code null} without radiation data: no last biome line
     */
    private static void addPlace(LangBuilder builder, ServerLevel level, LivingEntity living, BlockPos pos, @Nullable RadiationCapability cap) {
        PersistentIrradiatedZones zones = PersistentIrradiatedZones.get(level);
        builder
                .add(CreateNuclearLang.translate("command.radiation.info.zone.chunk",
                        String.valueOf(zones.containsChunk(new ChunkPos(pos))), zones.zoneCount()))
                .newLine();

        for (PersistentIrradiatedZones.ZoneExposure entry : zones.exposuresAt(level, BiomeRadiation.exposurePoint(living))) {
            IrradiatedZone zone = entry.zone();
            IrradiatedZone.Exposure exposure = entry.exposure();
            BlockPos center = zone.center();
            builder
                    .add(CreateNuclearLang.translate("command.radiation.info.zone",
                            center.getX(), center.getY(), center.getZ(), zone.radius(), format(zone.strength()),
                            format(zone.distanceTo(pos)), format(exposure.rate()), format(exposure.open()), format(exposure.blocked()),
                            format((level.getGameTime() - zone.createdAt()) / 20.0)))
                    .newLine();
        }

        ResourceKey<Biome> biomeKey = level.getBiome(pos).unwrapKey().orElse(null);
        if (biomeKey != null) {
            double value = RadiationRegistry.getRadiation(biomeKey, null);
            builder
                    .add(CreateNuclearLang.translate("command.radiation.info.biome",
                            convertResourceLocationToTranslateBiome(biomeKey.location()), format(value),
                            format(value * CNConfigs.server().radiation.biomeRateFactor.get())))
                    .newLine();
        }

        if (cap != null) {
            builder
                    .add(CreateNuclearLang.translate("command.radiation.info.last.biome",
                            convertResourceLocationToTranslateBiome(cap.getLastBiomeLocation())))
                    .newLine();
        }
    }

    private static String format(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    /** Same as {@link #format}, with the sign: "+0.25", "-0.50". */
    private static String formatSigned(double value) {
        return String.format(Locale.ROOT, "%+.2f", value);
    }

    /** @return seconds to cover {@code amount} at {@code perSecond}, "never" if {@code perSecond} is 0 or less */
    private static String time(double amount, double perSecond) {
        return perSecond > 0 ? format(amount / perSecond) : "never";
    }

    private static Component convertResourceLocationToTranslateBiome(@Nullable ResourceLocation biomeLoc) {
        return biomeLoc != null
            ? Component.translatable(String.join(".", "biome", biomeLoc.getNamespace(), biomeLoc.getPath()))
            : CreateNuclearLang.translateDirect("command.radiation.info.last.biome.unknown")
        ;
    }
}
