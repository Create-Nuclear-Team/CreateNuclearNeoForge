package net.nuclearteam.createnuclear;

import com.tterrag.registrate.util.entry.EntityEntry;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.nuclearteam.createnuclear.content.contraptions.irradiated.CNModelLayers;
import net.nuclearteam.createnuclear.content.contraptions.irradiated.cat.IrradiatedCat;
import net.nuclearteam.createnuclear.CNTags.CNEntityTags;
import net.nuclearteam.createnuclear.content.contraptions.irradiated.cat.IrradiatedCatModel;
import net.nuclearteam.createnuclear.content.contraptions.irradiated.cat.IrradiatedCatRenderer;
import net.nuclearteam.createnuclear.content.contraptions.irradiated.chicken.IrradiatedChicken;
import net.nuclearteam.createnuclear.content.contraptions.irradiated.chicken.IrradiatedChickenModel;
import net.nuclearteam.createnuclear.content.contraptions.irradiated.chicken.IrradiatedChickenRenderer;
import net.nuclearteam.createnuclear.content.contraptions.irradiated.cow.IrradiatedCow;
import net.nuclearteam.createnuclear.content.contraptions.irradiated.cow.IrradiatedCowModel;
import net.nuclearteam.createnuclear.content.contraptions.irradiated.cow.IrradiatedCowRenderer;
import net.nuclearteam.createnuclear.content.contraptions.irradiated.dragon.IrradiatedDragon;
import net.nuclearteam.createnuclear.content.contraptions.irradiated.dragon.IrradiatedDragonRenderer;
import net.nuclearteam.createnuclear.content.contraptions.irradiated.endcrystal.IrradiatedEndCrystal;
import net.nuclearteam.createnuclear.content.contraptions.irradiated.endcrystal.IrradiatedEndCrystalRenderer;
import net.nuclearteam.createnuclear.content.contraptions.irradiated.wolf.IrradiatedWolf;
import net.nuclearteam.createnuclear.content.contraptions.irradiated.wolf.IrradiatedWolfModel;
import net.nuclearteam.createnuclear.content.contraptions.irradiated.wolf.IrradiatedWolfRenderer;
import net.nuclearteam.createnuclear.content.equipment.armor.AntiRadiationArmorModel;
import net.nuclearteam.createnuclear.content.explosion.NuclearExplosionEntity;
import net.nuclearteam.createnuclear.content.potato.StuckRodEntity;
import net.nuclearteam.createnuclear.content.potato.StuckRodRenderer;

public class CNEntityType {

    public static final EntityEntry<NuclearExplosionEntity> NUCLEAR_EXPLOSION = CreateNuclear.REGISTRATE
        .entity("nuclear_explosion", NuclearExplosionEntity::new, MobCategory.MISC)
        .properties(p -> p.sized(1.0f, 1.0f))
        .lang("Nuclear Explosion")
        .renderer(() -> NoopRenderer::new)
        .register();

    public static final EntityEntry<IrradiatedCat> IRRADIATED_CAT = CreateNuclear.REGISTRATE
        .entity("irradiated_cat", IrradiatedCat::new, MobCategory.CREATURE)
        .loot((tb, e) -> tb.add(e, LootTable.lootTable()))
        .tag(CNEntityTags.IRRADIATED_IMMUNE.tag)
        .properties(p -> p.sized(0.6f, 0.7f))
        .lang("Irradiated Cat")
        .renderer(() -> IrradiatedCatRenderer::new)
        .attributes(IrradiatedCat::createAttributes)
        .register();

    public static final EntityEntry<IrradiatedChicken> IRRADIATED_CHICKEN = CreateNuclear.REGISTRATE
        .entity("irradiated_chicken", IrradiatedChicken::new, MobCategory.CREATURE)
        .loot((tb, e) -> tb.add(e, LootTable.lootTable()))
        .tag(CNEntityTags.IRRADIATED_IMMUNE.tag)
        .properties(p -> p.sized(0.6f, 0.7f))
        .lang("Irradiated Chicken")
        .renderer(() -> IrradiatedChickenRenderer::new)
        .attributes(IrradiatedChicken::createAttributes)
        .register();

    public static final EntityEntry<IrradiatedWolf> IRRADIATED_WOLF = CreateNuclear.REGISTRATE
        .entity("irradiated_wolf", IrradiatedWolf::new, MobCategory.CREATURE)
        .loot((tb, e) -> tb.add(e, LootTable.lootTable()))
        .tag(CNEntityTags.IRRADIATED_IMMUNE.tag)
        .properties(p -> p.sized(0.6f, 0.85f).eyeHeight(0.68f))
        .lang("Irradiated Wolf")
        .renderer(() -> IrradiatedWolfRenderer::new)
        .attributes(IrradiatedWolf::createAttributes)
        .register();

    public static final EntityEntry<IrradiatedCow> IRRADIATED_COW = CreateNuclear.REGISTRATE
        .entity("irradiated_cow", IrradiatedCow::new, MobCategory.CREATURE)
        .loot((tb, e) -> tb.add(e, LootTable.lootTable()))
        .tag(CNEntityTags.IRRADIATED_IMMUNE.tag)
        .properties(p -> p.sized(0.6f, 0.85f))
        .lang("Irradiated Cow")
        .renderer(() -> IrradiatedCowRenderer::new)
        .attributes(IrradiatedCow::createAttributes)
        .register();

    /** Visual only: uranium rod planted where a potato cannon shot hit (see StuckRodHandler). */
    public static final EntityEntry<StuckRodEntity> STUCK_ROD = CreateNuclear.REGISTRATE
        .<StuckRodEntity>entity("stuck_rod", StuckRodEntity::new, MobCategory.MISC)
        .properties(p -> p.sized(0.25f, 0.25f).noSummon().fireImmune().clientTrackingRange(8).updateInterval(Integer.MAX_VALUE))
        .lang("Stuck Rod")
        .renderer(() -> StuckRodRenderer::new)
    public static final EntityEntry<IrradiatedEndCrystal> IRRADIATED_END_CRYSTAL = CreateNuclear.REGISTRATE
        .<IrradiatedEndCrystal>entity("irradiated_end_crystal", IrradiatedEndCrystal::new, MobCategory.MISC)
        .properties(p -> p.sized(2.0f, 2.0f).fireImmune().clientTrackingRange(16).updateInterval(Integer.MAX_VALUE))
        .lang("Irradiated End Crystal")
        .renderer(() -> IrradiatedEndCrystalRenderer::new)
        .register();

    public static final EntityEntry<IrradiatedDragon> IRRADIATED_DRAGON = CreateNuclear.REGISTRATE
        .<IrradiatedDragon>entity("irradiated_dragon", IrradiatedDragon::new, MobCategory.MONSTER)
        // Always drops the radiation upgrade template.
        .loot((tb, e) -> tb.add(e, LootTable.lootTable().withPool(LootPool.lootPool()
            .setRolls(ConstantValue.exactly(1))
            .add(LootItem.lootTableItem(CNItems.RADIATION_UPGRADE_SMITHING_TEMPLATE.get())))))
        .tag(CNEntityTags.IRRADIATED_IMMUNE.tag)
        .properties(p -> p.sized(6.0f, 5.0f).fireImmune().clientTrackingRange(10))
        .lang("Irradiated Dragon")
        .renderer(() -> IrradiatedDragonRenderer::new)
        .attributes(IrradiatedDragon::createAttributes)
        .register();

   public static void registerModelLayer(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(CNModelLayers.IRRADIATED_CAT, IrradiatedCatModel::createBodyLayer);
        event.registerLayerDefinition(CNModelLayers.IRRADIATED_CHICKEN, IrradiatedChickenModel::createBodyLayer);
        event.registerLayerDefinition(CNModelLayers.IRRADIATED_WOLF, IrradiatedWolfModel::createBodyLayer);
        event.registerLayerDefinition(CNModelLayers.IRRADIATED_COW, IrradiatedCowModel::createBodyLayer);

        event.registerLayerDefinition(CNModelLayers.ANTI_RADIATION_ARMOR, AntiRadiationArmorModel::createBodyLayer);
   }

    public static void register() {}
}
