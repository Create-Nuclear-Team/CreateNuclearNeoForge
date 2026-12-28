package net.nuclearteam.createnuclear;

import com.simibubi.create.AllFluids;
import com.tterrag.registrate.builders.FluidBuilder.FluidTypeFactory;
import com.tterrag.registrate.util.entry.FluidEntry;
import net.createmod.catnip.theme.Color;
import net.minecraft.core.BlockPos;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.core.dispenser.DispenseItemBehavior;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.DispensibleContainerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.common.SoundActions;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import net.neoforged.neoforge.fluids.FluidInteractionRegistry;
import net.neoforged.neoforge.fluids.FluidInteractionRegistry.InteractionInformation;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidType;
import net.nuclearteam.createnuclear.content.decoration.palettes.CNPaletteStoneTypes;
import net.nuclearteam.createnuclear.content.radiation.ContagionOrigin;
import net.nuclearteam.createnuclear.content.radiation.capability.RadiationCapability;
import net.nuclearteam.createnuclear.foundation.advancement.CNAdvancement;
import net.nuclearteam.createnuclear.foundation.data.recipe.CNMaterialTags;
import net.nuclearteam.createnuclear.infrastructure.config.CNConfigs;
import org.joml.Vector3f;
import net.nuclearteam.createnuclear.CNTags.CNFluidTags;

import java.util.List;
import java.util.function.Supplier;

import net.nuclearteam.createnuclear.content.radiation.RadiationBucketItem;

public class CNFluids {
    public static final FluidEntry<BaseFlowingFluid.Flowing> URANIUM =
            CreateNuclear.REGISTRATE.standardFluid("uranium", SolidRenderedPlaceableFluidity.create(0x38FF08, () -> 1f / 32f))
                    .lang("Liquid Uranium")
                    .tag(CNFluidTags.URANIUM.tag, CNMaterialTags.URANIUM.fluid())
                    .properties(p -> p.viscosity(2500)
                        .density(1600)
                        .canSwim(false)
                        .sound(SoundActions.BUCKET_FILL, SoundEvents.BUCKET_FILL_LAVA)
                        .sound(SoundActions.BUCKET_EMPTY, SoundEvents.BUCKET_EMPTY_LAVA)
                        .canDrown(false)
                    )
                    .fluidProperties(f -> f.levelDecreasePerBlock(2)
                        .tickRate(15)
                        .slopeFindDistance(6)
                        .explosionResistance(100f)
                    )
                    .source(BaseFlowingFluid.Source::new)
                    .bucket((s, p) -> new RadiationBucketItem(s instanceof Fluid ? (Fluid) s : ((Supplier<? extends Fluid>) s).get(), p, 20))
                    .onRegister(CNFluids::registerFluidDispenseBehavior)
                    .tag(CNMaterialTags.URANIUM.buckets())
                    .lang("Uranium Bucket")
                    .build()
                    .register();

    public static final FluidEntry<BaseFlowingFluid.Flowing> THORIUM =
            CreateNuclear.REGISTRATE.standardFluid("thorium", SolidRenderedPlaceableFluidity.create(0x38f9ff, () -> 1f / 32f))
                    .lang("Liquid Thorium")
                    .tag(CNFluidTags.THORIUM.tag, CNMaterialTags.THORIUM.fluid())
                    .properties(p -> p.viscosity(200)
                        .density(100)
                        .canSwim(false)
                        .sound(SoundActions.BUCKET_FILL, SoundEvents.BUCKET_FILL_LAVA)
                        .sound(SoundActions.BUCKET_EMPTY, SoundEvents.BUCKET_EMPTY_LAVA)
                        .canDrown(false)
                    )
                    .fluidProperties(f -> f.levelDecreasePerBlock(2)
                        .tickRate(15)
                        .slopeFindDistance(6)
                        .explosionResistance(100f)
                    )
                    .source(BaseFlowingFluid.Source::new)
                    .bucket()
                    .onRegister(CNFluids::registerFluidDispenseBehavior)
                    .tag(CNMaterialTags.THORIUM.buckets())
                    .lang("Thorium Bucket")
                    .build()
                    .register();

    public static final FluidEntry<BaseFlowingFluid.Flowing> LIQUID_NITROGEN =
            CreateNuclear.REGISTRATE.standardFluid("nitrogen", SolidRenderedPlaceableFluidity.create(0x23ECD5, () -> 1f / 16f))
                    .lang("Liquid Nitrogen")
                    .tag(CNFluidTags.NITROGEN.tag, CNMaterialTags.NITROGEN.fluid())
                    .properties(p -> p.viscosity(1000)
                        .density(1000)
                        .canSwim(true)
                        .sound(SoundActions.BUCKET_FILL, SoundEvents.BUCKET_FILL_AXOLOTL)
                        .sound(SoundActions.BUCKET_EMPTY, SoundEvents.BUCKET_EMPTY_FISH)
                        .canDrown(false)
                    )
                    .fluidProperties(f -> f.levelDecreasePerBlock(5)
                        .tickRate(10)
                        .slopeFindDistance(6)
                        .explosionResistance(100f)
                    )
                    .source(BaseFlowingFluid.Source::new)
                    .bucket()
                    .onRegister(CNFluids::registerFluidDispenseBehavior)
                    .lang("Nitrogen Bucket")
                    .tag(CNMaterialTags.NITROGEN.buckets())
                    .build()
                    .register();


    public static void register() {}

    /**
     * Effects of the mod fluids on the entities inside them, every tick.
     * Was on {@code LivingVisibilityEvent}, which only fires when a mob checks the visibility of the entity:
     * the uranium contagion and the nitrogen freeze applied at random intervals.
     */
    public static void handleFluidEffect(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity entity)) return;
        if (!entity.isAlive() || entity.isSpectator()) return;

        Level level = entity.level();

        // 1. Uranium: radiation rate while inside (contact_rate_uranium_fluid of the server config; server side only,
        // handled by applyContactRate)
        if (entity.isInFluidType(URANIUM.getType())) {
            RadiationCapability.applyContactRate(entity, CNConfigs.server().radiation.contactRateUraniumFluid.get(), ContagionOrigin.URANIUM_FLUID);
        }

        // 2. Liquid nitrogen: freezes the entity like powder snow
        else if (entity.isInFluidType(LIQUID_NITROGEN.getType())) {
            // Extinguish fire immediately on contact
            if (entity.isOnFire()) {
                entity.clearFire();
            }

            if (entity instanceof  Player player && player.isSwimming()) {
                CNAdvancement.CRYOGENIC_BAPTISM.awardTo(player);
            }

            int currentTicks = entity.getTicksFrozen();
            int maxTicks = entity.getTicksRequiredToFreeze();
            int freezeSpeed = 3;

            if (level.isClientSide) {
                // Target maxTicks + 1 so vanilla's client-side -1 decay settles exactly at maxTicks
                entity.setTicksFrozen(Math.min(maxTicks + 1, currentTicks + freezeSpeed + 1));
            } else {
                // Target maxTicks + 2 so vanilla's server-side -2 decay settles exactly at maxTicks
                entity.setTicksFrozen(Math.min(maxTicks + 2, currentTicks + freezeSpeed + 2));

                // Check the freeze state after applying the compensation above
                if (entity.getTicksFrozen() >= maxTicks && entity.tickCount % 10 == 0) {
                    entity.hurt(entity.damageSources().freeze(), 2.0F);
                }

                entity.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1, true, false, false));
            }
        }

        // 3. Thorium: burns the entity like lava
        else if (entity.isInFluidType(THORIUM.getType())) {
            entity.lavaHurt();
        }
    }

    public static void registerFluidInteractions() {
        // Supplier for the common BlockState to return (Autunite)
        Supplier<BlockState> autuniteState = () -> CNPaletteStoneTypes.AUTUNITE.getBaseBlock().get().defaultBlockState();

        // The FluidType that all interactions will target (uranium)
        FluidType uraniumType = URANIUM.get().getFluidType();

        // List of source FluidTypes we want to register (lava and water)
        List<FluidType> sourceFluids = List.of(
            NeoForgeMod.LAVA_TYPE.value(),
            NeoForgeMod.WATER_TYPE.value()
        );

        // Loop over each source fluid and register the interaction
        for (FluidType source : sourceFluids) {
            FluidInteractionRegistry.addInteraction(source, new InteractionInformation(uraniumType, fs -> autuniteState.get()));
        }
    }

    private static class SolidRenderedPlaceableFluidity extends AllFluids.TintedFluidType {

        private Vector3f fogColor;
        private int fogIntColor;
        private Supplier<Float> fogDistance;

        public static FluidTypeFactory create(int fogColor, Supplier<Float> fogDistance) {
            return (p, s, f) -> {
                SolidRenderedPlaceableFluidity fluidtype = new SolidRenderedPlaceableFluidity(p,s,f);
                fluidtype.fogColor = new Color(fogColor, false).asVectorF();
                fluidtype.fogIntColor = fogColor;
                fluidtype.fogDistance = fogDistance;
                return fluidtype;
            };
        }


        private SolidRenderedPlaceableFluidity(Properties properties, ResourceLocation stillTecture, ResourceLocation flowingTexture) {
            super(properties, stillTecture, flowingTexture);
        }

        @Override
        protected int getTintColor(FluidStack stack) {
            return NO_TINT;
        }

        @Override
        protected int getTintColor(FluidState state, BlockAndTintGetter getter, BlockPos pos) {
            return fogIntColor;
        }

        @Override
        protected Vector3f getCustomFogColor() {
            return fogColor;
        }

        @Override
        protected float getFogDistanceModifier() {
            return fogDistance.get();
        }
    }

    private static final DispenseItemBehavior DEFAULT = new DefaultDispenseItemBehavior();
    private static final DispenseItemBehavior DISPENSE_FLUID = new DefaultDispenseItemBehavior(){
        @Override
        protected ItemStack execute(BlockSource pSource, ItemStack pStack) {
            DispensibleContainerItem dispensibleContainerItem = (DispensibleContainerItem) pStack.getItem();
            BlockPos pos = pSource.pos().relative(pSource.state().getValue(DispenserBlock.FACING));
            Level level = pSource.level();
            if (dispensibleContainerItem.emptyContents(null, level, pos, null, pStack)) {
                return new ItemStack(Items.BUCKET);
            }
            return DEFAULT.dispense(pSource, pStack);
        }
    };

    private static void registerFluidDispenseBehavior(BucketItem bucket) {
        DispenserBlock.registerBehavior(bucket, DISPENSE_FLUID);
    }
}
