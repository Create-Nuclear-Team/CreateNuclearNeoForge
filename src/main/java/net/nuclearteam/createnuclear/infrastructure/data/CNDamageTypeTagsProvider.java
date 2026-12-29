package net.nuclearteam.createnuclear.infrastructure.data;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.PackOutput;
import net.minecraft.data.tags.TagsProvider;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageType;
import net.neoforged.neoforge.common.data.ExistingFileHelper;
import net.nuclearteam.createnuclear.CNDamageTypes;
import net.nuclearteam.createnuclear.CreateNuclear;

import java.util.concurrent.CompletableFuture;

// DamageType is a datapack registry: our entries (CNDamageTypes) only exist in the enriched
// HolderLookup.Provider produced by GeneratedEntriesProvider, not in Registrate's own lookup
// provider. That's why this is a plain TagsProvider wired manually in CreateNuclearDatagen,
// instead of a Registrate dynamic tag generator (which would fail validation, missing references).
public class CNDamageTypeTagsProvider extends TagsProvider<DamageType> {
    public CNDamageTypeTagsProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> lookupProvider, ExistingFileHelper existingFileHelper) {
        super(output, Registries.DAMAGE_TYPE, lookupProvider, CreateNuclear.MOD_ID, existingFileHelper);
    }

    /**
     * Vanilla tags for the radiation damage types: {@code radiation} (Radiation effect) and {@code fan_radiation}
     * (direct hit of an enriching fan, {@code CNFanProcessingTypes}).
     * <ul>
     *   <li>{@code radiation}: armor points ({@code bypasses_armor}) and Protection ({@code bypasses_enchantments})
     *       do not reduce it. Only the radiation resistance ({@code IRRADIATED_RESISTANCE}, the anti-radiation
     *       suit) does, applied by {@code RadiationEffect} before {@code hurt}.</li>
     *   <li>{@code fan_radiation}: left out of both tags. The fan hit is not scaled by the radiation resistance,
     *       so armor points (the suit's included) and Protection are what protect from it.</li>
     * </ul>
     * The Resistance effect reduces both ({@code bypasses_resistance} is an open question).
     *
     * @param provider lookup with our damage types (see the class comment)
     */
    @Override
    protected void addTags(HolderLookup.Provider provider) {
        // No knockback: the hit comes from the dose, not from a direction
        tag(DamageTypeTags.NO_KNOCKBACK)
            .add(CNDamageTypes.RADIATION)
            .add(CNDamageTypes.FAN_RADIATION)
        ;

        // Armor points do not protect (decided 29/12/2026): the suit acts through its resistance attribute instead.
        // Not fan_radiation: that hit ignores the resistance, its armor is the suit's only protection there
        tag(DamageTypeTags.BYPASSES_ARMOR)
            .add(CNDamageTypes.RADIATION)
        ;

        // Protection enchantments do not protect either (same exception for fan_radiation)
        tag(DamageTypeTags.BYPASSES_ENCHANTMENTS)
            .add(CNDamageTypes.RADIATION)
        ;
    }

    @Override
    public String getName() {
        return "CreateNuclear Damage Type Tags";
    }
}
