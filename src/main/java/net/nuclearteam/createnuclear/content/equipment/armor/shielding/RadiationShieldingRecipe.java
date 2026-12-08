package net.nuclearteam.createnuclear.content.equipment.armor.shielding;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.level.Level;
import net.nuclearteam.createnuclear.CNDataComponents;
import net.nuclearteam.createnuclear.CNRecipeTypes;

import java.util.stream.Stream;

/**
 * Smithing table recipe: template + any armor piece accepted by {@link RadiationShielding#canShield} + addition
 * gives the same piece (enchantments, trim, damage, name... kept) marked as radiation shielded.
 * <p>
 * The base cannot be expressed as an {@link Ingredient} ("any armor, from any mod"), so it is checked in
 * code; only the template and the addition come from the recipe JSON.
 */
public class RadiationShieldingRecipe implements SmithingRecipe {
    final Ingredient template;
    final Ingredient addition;

    public RadiationShieldingRecipe(Ingredient template, Ingredient addition) {
        this.template = template;
        this.addition = addition;
    }

    @Override
    public boolean matches(SmithingRecipeInput input, Level level) {
        return this.template.test(input.template()) && RadiationShielding.canShield(input.base()) && this.addition.test(input.addition());
    }

    @Override
    public ItemStack assemble(SmithingRecipeInput input, HolderLookup.Provider registries) {
        ItemStack result = input.base().copyWithCount(1);
        result.set(CNDataComponents.RADIATION_SHIELDED, Unit.INSTANCE);
        return result;
    }

    /** Example result, only used for display (the real one is a copy of the base). */
    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        ItemStack example = new ItemStack(Items.IRON_CHESTPLATE);
        example.set(CNDataComponents.RADIATION_SHIELDED, Unit.INSTANCE);
        return example;
    }

    @Override
    public boolean isTemplateIngredient(ItemStack stack) {
        return this.template.test(stack);
    }

    @Override
    public boolean isBaseIngredient(ItemStack stack) {
        return RadiationShielding.canShield(stack);
    }

    @Override
    public boolean isAdditionIngredient(ItemStack stack) {
        return this.addition.test(stack);
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return CNRecipeTypes.RADIATION_SHIELDING_SERIALIZER.get();
    }

    @Override
    public boolean isIncomplete() {
        return Stream.of(this.template, this.addition).anyMatch(Ingredient::hasNoItems);
    }

    public static class Serializer implements RecipeSerializer<RadiationShieldingRecipe> {
        private static final MapCodec<RadiationShieldingRecipe> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Ingredient.CODEC.fieldOf("template").forGetter(r -> r.template),
            Ingredient.CODEC.fieldOf("addition").forGetter(r -> r.addition)
        ).apply(instance, RadiationShieldingRecipe::new));

        private static final StreamCodec<RegistryFriendlyByteBuf, RadiationShieldingRecipe> STREAM_CODEC = StreamCodec.composite(
            Ingredient.CONTENTS_STREAM_CODEC, r -> r.template,
            Ingredient.CONTENTS_STREAM_CODEC, r -> r.addition,
            RadiationShieldingRecipe::new
        );

        @Override
        public MapCodec<RadiationShieldingRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, RadiationShieldingRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
