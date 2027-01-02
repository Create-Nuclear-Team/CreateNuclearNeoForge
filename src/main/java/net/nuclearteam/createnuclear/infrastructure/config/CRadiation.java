package net.nuclearteam.createnuclear.infrastructure.config;

import net.createmod.catnip.config.ConfigBase;
import net.minecraft.MethodsReturnNonnullByDefault;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.ConfigValue;
import net.nuclearteam.createnuclear.content.radiation.gas.GasOverlapMode;

import java.util.List;

@MethodsReturnNonnullByDefault
public class CRadiation extends ConfigBase {
    /** Upper bound of the radiation thresholds: item radiation adds up without cap, so leave plenty of room. */
    private static final int MAX_THRESHOLD = 1000;

    public final ConfigBool enabledItemRadiation = b(true, "enabled_item_radiation", Comments.enabled);
    // No-effect threshold. 0.5 is a first value, still to tune: it only delays Radiation I by
    // 0.5 / (rate × gain_speed) seconds, it does not make a low rate safe. The proximity curve keeps 0.1 of the
    // strength at the edge (RadiationProximity floor): ~20 / strength seconds anywhere in a cloud, 1.3 s for strength 15.
    // Its max (1) and the min of radiation_level_1..3 (1) keep it below Radiation II without any order check
    public final ConfigFloat radiationLevel0 = f(0.5F, 0F, 1F, "radiation_level_0", Comments.radiationLevel0);
    public final ConfigInt radiationLevel1 = i(10, 1, MAX_THRESHOLD, "radiation_level_1", Comments.radiationLevel1);
    public final ConfigInt radiationLevel2 = i(25, 1, MAX_THRESHOLD, "radiation_level_2", Comments.radiationLevel2);
    public final ConfigInt radiationLevel3 = i(50, 1, MAX_THRESHOLD, "radiation_level_3", Comments.radiationLevel3);
    public final ConfigInt amplifierLevel0 = i(0, 0, 10, "amplifier_level_0", Comments.amplifierLevel0);
    public final ConfigInt amplifierLevel1 = i(1, 0, 10, "amplifier_level_1", Comments.amplifierLevel1);
    public final ConfigInt amplifierLevel2 = i(2, 0, 10, "amplifier_level_2", Comments.amplifierLevel2);
    public final ConfigInt amplifierLevel3 = i(3, 0, 10, "amplifier_level_3", Comments.amplifierLevel3);
    public final ConfigEnum<GasOverlapMode> gasOverlapMode = e(GasOverlapMode.MAX, "gas_overlap_mode", Comments.gasOverlapMode);
    public final ConfigBool gasAffectsMobs = b(true, "gas_affects_mobs", Comments.gasAffectsMobs);
    public final ConfigFloat gainSpeed = f(0.25f, 0, 100, "gain_speed", Comments.gainSpeed);
    public final ConfigFloat itemRateFactor = f(0.02f, 0, 10, "item_rate_factor", Comments.itemRateFactor);
    public final ConfigFloat biomeRateFactor = f(0.1f, 0, 10, "biome_rate_factor", Comments.biomeRateFactor);
    public final ConfigFloat maxDose = f(75f, 1, MAX_THRESHOLD, "max_dose", Comments.maxDose);
    public final ConfigInt decayDelay = i(10, 0, 3600, "decay_delay", Comments.decayDelay);
    public final ConfigFloat decayPerSecond = f(0.5f, 0, 1000, "decay_per_second", Comments.decayPerSecond);
    public final ConfigFloat effectDosePerSecond = f(0.1f, 0, 100, "effect_dose_per_second", Comments.effectDosePerSecond);
    public final ConfigFloat contagionCoefficient = f(0.5f, 0, 0.99f, "contagion_coefficient", Comments.contagionCoefficient);
    public final ConfigFloat entitySourceStrengthPerLevel = f(2f, 0, 100, "entity_source_strength_per_level", Comments.entitySourceStrengthPerLevel);
    public final ConfigFloat entitySourceRangePerLevel = f(3f, 0, 16, "entity_source_range_per_level", Comments.entitySourceRangePerLevel);
    public final ConfigBool geigerEnabled = b(true, "geiger_enabled", Comments.geigerEnabled);
    public final ConfigBool geigerRequiresItem = b(true, "geiger_requires_item", Comments.geigerRequiresItem);
    public final ConfigBool geigerCountsItems = b(false, "geiger_counts_items", Comments.geigerCountsItems);
    public final ConfigFloat geigerThresholdLow = f(0f, 0, 100, "geiger_threshold_low", Comments.geigerThresholdLow);
    public final ConfigFloat geigerThresholdMedium = f(15f, 0, 100, "geiger_threshold_medium", Comments.geigerThresholdMedium);
    public final ConfigFloat geigerThresholdHigh = f(40f, 0, 100, "geiger_threshold_high", Comments.geigerThresholdHigh);
    public final ConfigFloat contactRateUraniumFluid = f(10f, 0, MAX_THRESHOLD, "contact_rate_uranium_fluid", Comments.contactRateUraniumFluid);
    public final ConfigFloat contactRateCampfire = f(4f, 0, MAX_THRESHOLD, "contact_rate_campfire", Comments.contactRateCampfire);
    public final ConfigFloat contactRateFan = f(6f, 0, MAX_THRESHOLD, "contact_rate_fan", Comments.contactRateFan);
    public final ConfigFloat contactRatePipeLeak = f(20f, 0, MAX_THRESHOLD, "contact_rate_pipe_leak", Comments.contactRatePipeLeak);
    public final ConfigFloat explosionZoneStrength = f(25f, 0, MAX_THRESHOLD, "explosion_zone_strength", Comments.explosionZoneStrength);
    // Bounded to 16: up to this many blocks read per zone and per entity, every tick
    public final ConfigInt explosionZoneWallDepth = i(8, 0, 16, "explosion_zone_wall_depth", Comments.explosionZoneWallDepth);
    // Must stay last: values declared after a nested() end up inside its sub-section ([Radiation.lists])
    public final ConfiguredLists configuredLists = nested(0, ConfiguredLists::new, Comments.list);

    @Override
    public String getName() {
        return "Radiation";
    }

    private static class Comments {
        static String enabled = "Global radiation switch. When disabled, no radiation effect is applied at all: "
                + "items, biomes, contagion and radiation gas. The key name is kept for compatibility.";
        static String radiationLevel0 = "Accumulated dose up to which no Radiation effect applies (no-effect threshold).\n"
                + "Above it, Radiation I applies (amplifier_level_0). 0 = any dose gives Radiation I.\n"
                + "At most 1, so it always stays below radiation_level_1.";
        static String radiationLevel1 = "Accumulated dose from which Radiation II applies (amplifier_level_1).\n"
                + "Any dose above radiation_level_0 and below this threshold applies Radiation I (amplifier_level_0).";
        static String radiationLevel2 = "Accumulated dose from which Radiation III applies (amplifier_level_2). "
                + "Should be greater than radiation_level_1.";
        static String radiationLevel3 = "Accumulated dose from which Radiation IV applies (amplifier_level_3). "
                + "Should be greater than radiation_level_2.";
        static String amplifierLevel0 = "Effect amplifier applied above radiation_level_0 and below radiation_level_1 (0 = Radiation I).";
        static String amplifierLevel1 = "Effect amplifier applied from radiation_level_1 (1 = Radiation II).";
        static String amplifierLevel2 = "Effect amplifier applied from radiation_level_2 (2 = Radiation III).";
        static String amplifierLevel3 = "Effect amplifier applied from radiation_level_3 (3 = Radiation IV).";
        static String list = "Lists related to radiation configuration, for example the entity blacklist.";
        static String blackListEntity =
                "List of entity IDs excluded from radiation effects. Use registry names like \"minecraft:armor_stand\".\n\n"
                        + "How to edit:\n"
                        + "- Add entries as namespace:entity_name strings.\n"
                        + "- Example: \"minecraft:armor_stand\"\n"
                        + "- Remove an entry to stop excluding it.\n";
        static String gasOverlapMode = "How several radiation gas sources reaching the same block are combined.\n"
                + "MAX: the strongest source wins (no addition).\n"
                + "SUM: contributions of every source are added, so a point surrounded by several sources receives more.";
        static String gasAffectsMobs = "When enabled, radiation gas also irradiates mobs, not only players.\n"
                + "To exclude specific mobs, add them to the entity type tag createnuclear:irradiated_immune "
                + "or to lists.entity_blacklist.";
        static String gainSpeed = "Accumulated dose gained per second for each point of radiation rate, before resistance.\n"
                + "Every source (items, biome, gas, contacts, irradiated entities) is a rate that fills the accumulated dose; "
                + "the Radiation level follows that dose (radiation_level_1..3). There is no cap: even a weak source "
                + "ends up giving Radiation IV, only more slowly.\n"
                + "Example with 0.25: a rate of 14.8 (1 block from a strength 15 source) reaches 50 in ~14 s.";
        static String itemRateFactor = "Radiation rate per point of item radiation (registry values: a uranium rod is 100, "
                + "raw uranium 3 per item). 0.02 => one uranium rod gives a rate of 2.";
        static String biomeRateFactor = "Radiation rate per point of biome radiation (Irradiated Land is 25). 0.1 => rate 2.5.\n"
                + "Not used inside the zone of an explosion, which has its own rate.";
        static String maxDose = "Maximum accumulated dose. Keep it above radiation_level_3, so that every source can still "
                + "give Radiation IV. Bounds the recovery time after a long stay in an irradiated area: "
                + "with 75 and decay_per_second 0.5, below Radiation IV in ~50 s and back to 0 in ~150 s (after decay_delay).";
        static String decayDelay = "Seconds without any gain before the accumulated dose starts decreasing.\n"
                + "Any new gain restarts the delay.";
        static String decayPerSecond = "Accumulated dose lost per second once decay_delay has passed.";
        static String effectDosePerSecond = "A Radiation effect applied from outside (potion, yellowcake, /effect, other mods) "
                + "is converted into a one-off dose: the threshold of its level (radiation_level_0 for Radiation I, then radiation_level_1..3) "
                + "+ seconds × this value, before resistance. The effect gives its level; its duration adds a margin.\n"
                + "Example with 0.1: Radiation potion I (45 s) => 5; potion II (20 s) => 12; yellowcake (Radiation III, 30 s) => 28.";
        static String contagionCoefficient = "Contagion between entities is capped: an irradiated entity cannot raise a "
                + "neighbour's dose above this coefficient × its own dose. Must stay below 1, so that a group of "
                + "irradiated mobs cannot keep each other irradiated forever.";
        static String entitySourceStrengthPerLevel = "An irradiated entity is a radiation source: its strength is this value × "
                + "its Radiation level (I = 1 ... IV = 4). A neighbour receives strength × proximity(distance), the same "
                + "curve as the gas, as a rate (see gain_speed), capped by contagion_coefficient.";
        static String entitySourceRangePerLevel = "Range in blocks of an irradiated entity: this value × its Radiation level. "
                + "With 3: 3 blocks for Radiation I, 12 blocks for Radiation IV.";
        static String geigerEnabled = "Enable the Geiger counter clicks heard by players exposed to radiation.";
        static String geigerRequiresItem = "When enabled, a player only hears the clicks while holding an item of the "
                + "createnuclear:geiger_detectors item tag in the main hand, offhand or a Curios slot (the Geiger Counter by default).\n"
                + "Nearby players (16 blocks) also hear the clicks of a held or worn detector. "
                + "When disabled, every player hears their own exposure, without a detector.";
        static String geigerCountsItems = "When enabled, radioactive items in the inventory also make the Geiger counter click.\n"
                + "Only affects the sound: items still apply the Irradiated effect either way.";
        static String geigerThresholdLow = "Exposure (0-100%) above which the Geiger counter starts clicking slowly.\n"
                + "100% is the dose of a full radiation gas exposure; biome (and item) doses are converted on the same scale.";
        static String geigerThresholdMedium = "Exposure (0-100%) from which the Geiger counter clicks at a medium rate. "
                + "Should be greater than geiger_threshold_low.";
        static String geigerThresholdHigh = "Exposure (0-100%) from which the Geiger counter clicks at a high rate. "
                + "Should be greater than geiger_threshold_medium.";
        static String contactRateUraniumFluid = "Radiation rate while inside uranium fluid (see gain_speed). "
                + "With 10 and gain_speed 0.25: +2.5 dose per second.";
        static String contactRateCampfire = "Radiation rate while standing in a lit enriching campfire (see gain_speed).";
        static String contactRateFan = "Radiation rate while in the air flow of an enriching fan (see gain_speed).";
        static String contactRatePipeLeak = "Radiation rate while in the leak of an open pipe of uranium fluid (see gain_speed).";
        static String explosionZoneStrength = "Strength of the radiation zone left by a nuclear explosion: rate at its centre, "
                + "decreasing towards its edge with the same curve as the radiation gas. With 25, the edge gives 2.5, "
                + "the rate of the Irradiated Land biome.\n"
                + "Stored with each zone when it is created: changing this value only affects new explosions.";
        static String explosionZoneWallDepth = "How many blocks around an entity block the radiation of an explosion zone, "
                + "on the line from the entity to the centre of the explosion.\n"
                + "Each block removes its blocking value from the zone strength, in proportion: with a strength of 25, "
                + "one stone block (13.8) removes 55% of the rate, two stop it. Blocks further away than this do not count, "
                + "so a shelter protects but a distant hill does not.\n"
                + "0 = walls do not block the zone. Up to 16, as these blocks are read every tick.";
    }

    public static class ConfiguredLists extends ConfigBase {
        private static ConfigValue<List<? extends String>> ENTITY_BLACKLIST = null;

        @Override
        public void registerAll(ModConfigSpec.Builder builder) {

            ENTITY_BLACKLIST = builder
                .comment(Comments.blackListEntity)
                .defineListAllowEmpty(
                    List.of("entity_blacklist"),
                    () -> List.of(
                        "minecraft:armor_stand",
                        "minecraft:item_frame",
                        "minecraft:glow_item_frame"
                    ),
                    obj -> obj instanceof String
                );
        }

        @Override
        public String getName() {
            return "lists";
        }

        public List<? extends String> getEntityBlackList() {
            return ENTITY_BLACKLIST.get();
        }
    }
}
