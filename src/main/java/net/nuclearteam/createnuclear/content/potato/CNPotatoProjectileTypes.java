package net.nuclearteam.createnuclear.content.potato;

import com.simibubi.create.api.equipment.potatoCannon.PotatoCannonProjectileType;
import com.simibubi.create.api.registry.CreateRegistries;
import com.simibubi.create.content.equipment.potatoCannon.AllPotatoProjectileEntityHitActions;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.nuclearteam.createnuclear.CNEffects;
import net.nuclearteam.createnuclear.CreateNuclear;
import net.nuclearteam.createnuclear.CNItems;

public class CNPotatoProjectileTypes {

    public static void bootstrap(BootstrapContext<PotatoCannonProjectileType> ctx) {
        register(ctx, "uranium_rod", new PotatoCannonProjectileType.Builder()
                        .damage(5)
                        .reloadTicks(20)
                        .velocity(1.75f)
                        .knockback(1.5f)
                        .addItems(CNItems.URANIUM_ROD.get())
                        .onEntityHit(new AllPotatoProjectileEntityHitActions.PotionEffect(CNEffects.RADIATION, 2, 2000, false))
        );
    }

    private static void register(BootstrapContext<PotatoCannonProjectileType> ctx, String name,
                                 PotatoCannonProjectileType.Builder builder) {
        ctx.register(
                ResourceKey.create(CreateRegistries.POTATO_PROJECTILE_TYPE,
                        ResourceLocation.fromNamespaceAndPath(CreateNuclear.MOD_ID, name)),
                builder.build()
        );
    }
}
