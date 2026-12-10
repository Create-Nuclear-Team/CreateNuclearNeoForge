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
    public final ConfigInt radiationLevel1 = i(10, 0, MAX_THRESHOLD, "radiation_level_1", Comments.radiationLevel1);
    public final ConfigInt radiationLevel2 = i(25, 0, MAX_THRESHOLD, "radiation_level_2", Comments.radiationLevel2);
    public final ConfigInt radiationLevel3 = i(50, 0, MAX_THRESHOLD, "radiation_level_3", Comments.radiationLevel3);
    public final ConfigInt amplifierLevel0 = i(0, 0, 10, "amplifier_level_0", Comments.amplifierLevel0);
    public final ConfigInt amplifierLevel1 = i(1, 0, 10, "amplifier_level_1", Comments.amplifierLevel1);
    public final ConfigInt amplifierLevel2 = i(2, 0, 10, "amplifier_level_2", Comments.amplifierLevel2);
    public final ConfigInt amplifierLevel3 = i(3, 0, 10, "amplifier_level_3", Comments.amplifierLevel3);
    public final ConfigEnum<GasOverlapMode> gasOverlapMode = e(GasOverlapMode.MAX, "gas_overlap_mode", Comments.gasOverlapMode);
    public final ConfigBool gasAffectsMobs = b(true, "gas_affects_mobs", Comments.gasAffectsMobs);
    // Must stay last: values declared after a nested() end up inside its sub-section ([Radiation.lists])
    public final ConfiguredLists configuredLists = nested(0, ConfiguredLists::new, Comments.list);

    @Override
    public String getName() {
        return "Radiation";
    }

    private static class Comments {
        static String enabled = "Global radiation switch. When disabled, no radiation effect is applied at all: "
                + "items, biomes, contagion and radiation gas. The key name is kept for compatibility.";
        static String radiationLevel1 = "Radiation value from which Radiation II applies (amplifier_level_1).\n"
                + "Any value above 0 and below this threshold applies Radiation I (amplifier_level_0).";
        static String radiationLevel2 = "Radiation value from which Radiation III applies (amplifier_level_2). "
                + "Should be greater than radiation_level_1.";
        static String radiationLevel3 = "Radiation value from which Radiation IV applies (amplifier_level_3). "
                + "Should be greater than radiation_level_2.";
        static String amplifierLevel0 = "Effect amplifier applied above 0 and below radiation_level_1 (0 = Radiation I).";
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
