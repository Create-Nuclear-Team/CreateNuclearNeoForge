package net.nuclearteam.createnuclear.content.equipment.armor.shielding;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SmithingTemplateItem;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.ItemAttributeModifierEvent;
import net.nuclearteam.createnuclear.CNAttributes;
import net.nuclearteam.createnuclear.CNDataComponents;
import net.nuclearteam.createnuclear.CreateNuclear;
import net.nuclearteam.createnuclear.content.equipment.armor.AntiRadiationArmorItem;

import java.util.List;

/**
 * Radiation shielding upgrade: the smithing template dropped by the irradiated dragon makes any armor
 * piece resist radiation, so players are not stuck with the weak anti-radiation suit.
 * <p>
 * A shielded piece carries the {@link CNDataComponents#RADIATION_SHIELDED} marker, and gets the same
 * {@link CNAttributes#IRRADIATED_RESISTANCE} bonus per piece as the anti-radiation suit (a full set is
 * fully protected). The bonus is added through {@link ItemAttributeModifierEvent} rather than stored on
 * the stack, so the piece keeps its own default modifiers (armor, toughness...) untouched.
 */
@EventBusSubscriber(modid = CreateNuclear.MOD_ID)
public final class RadiationShielding {

    /** Resistance per shielded piece, the same as one anti-radiation suit piece. */
    public static final double RESISTANCE_PER_PIECE = AntiRadiationArmorItem.RADIATION_VALUE;

    public static final String TEMPLATE_ID = "radiation_shielding_upgrade_smithing_template";

    private static final String KEY = "radiation_shielding_upgrade";
    private static final ResourceLocation EMPTY_SLOT_HELMET = ResourceLocation.withDefaultNamespace("item/empty_armor_slot_helmet");
    private static final ResourceLocation EMPTY_SLOT_CHESTPLATE = ResourceLocation.withDefaultNamespace("item/empty_armor_slot_chestplate");
    private static final ResourceLocation EMPTY_SLOT_LEGGINGS = ResourceLocation.withDefaultNamespace("item/empty_armor_slot_leggings");
    private static final ResourceLocation EMPTY_SLOT_BOOTS = ResourceLocation.withDefaultNamespace("item/empty_armor_slot_boots");
    private static final ResourceLocation EMPTY_SLOT_INGOT = ResourceLocation.withDefaultNamespace("item/empty_slot_ingot");

    private RadiationShielding() {}

    /** Lang key of the template tooltip lines, e.g. {@code item.createnuclear.smithing_template.radiation_shielding_upgrade.applies_to}. */
    public static String templateLangKey(String suffix) {
        return Util.makeDescriptionId("item", CreateNuclear.asResource("smithing_template." + KEY + "." + suffix));
    }

    public static String upgradeLangKey() {
        return Util.makeDescriptionId("upgrade", CreateNuclear.asResource(KEY));
    }

    public static SmithingTemplateItem createTemplate() {
        return new SmithingTemplateItem(
            Component.translatable(templateLangKey("applies_to")).withStyle(ChatFormatting.BLUE),
            Component.translatable(templateLangKey("ingredients")).withStyle(ChatFormatting.BLUE),
            Component.translatable(upgradeLangKey()).withStyle(ChatFormatting.GRAY),
            Component.translatable(templateLangKey("base_slot_description")),
            Component.translatable(templateLangKey("additions_slot_description")),
            List.of(EMPTY_SLOT_HELMET, EMPTY_SLOT_CHESTPLATE, EMPTY_SLOT_LEGGINGS, EMPTY_SLOT_BOOTS),
            List.of(EMPTY_SLOT_INGOT)
        );
    }

    public static boolean isShielded(ItemStack stack) {
        return stack.has(CNDataComponents.RADIATION_SHIELDED);
    }

    /**
     * Any helmet, chestplate, leggings or boots (vanilla or modded {@link ArmorItem}) that is not already
     * protected: the anti-radiation suit and already shielded pieces are refused. Animal armor (body slot)
     * is refused too: only players' radiation matters here.
     */
    public static boolean canShield(ItemStack stack) {
        if (stack.isEmpty() || isShielded(stack))
            return false;
        if (!(stack.getItem() instanceof ArmorItem armor) || stack.getItem() instanceof AntiRadiationArmorItem)
            return false;
        return armor.getType() != ArmorItem.Type.BODY;
    }

    @SubscribeEvent
    public static void onItemAttributeModifiers(ItemAttributeModifierEvent event) {
        ItemStack stack = event.getItemStack();
        if (!isShielded(stack) || !(stack.getItem() instanceof ArmorItem armor))
            return;
        // One id per slot, distinct from the anti-radiation suit ones, so pieces stack up to 1.0.
        String slot = armor.getType().getName();
        event.addModifier(
            CNAttributes.IRRADIATED_RESISTANCE,
            new AttributeModifier(CreateNuclear.asResource("radiation_shielding_" + slot), RESISTANCE_PER_PIECE, AttributeModifier.Operation.ADD_VALUE),
            EquipmentSlotGroup.bySlot(armor.getEquipmentSlot())
        );
    }
}
