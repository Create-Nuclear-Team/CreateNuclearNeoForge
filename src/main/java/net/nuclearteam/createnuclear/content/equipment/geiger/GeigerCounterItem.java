package net.nuclearteam.createnuclear.content.equipment.geiger;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.nuclearteam.createnuclear.CNSoundEvents;
import net.nuclearteam.createnuclear.api.radiation.RadiationRegistry;
import net.nuclearteam.createnuclear.content.radiation.gas.RadiationGasExposure;

public class GeigerCounterItem extends Item {
    public GeigerCounterItem(Properties properties) {
        super(properties);
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slotId, boolean isSelected) {
        if (!(level instanceof ServerLevel serverLevel)) return;
        if (!(entity instanceof Player player)) return;

        if (!isSelected && player.getOffhandItem() != stack) return;

        // 1. Radiation du gaz + du biome
        double radiation = RadiationGasExposure.getDose(serverLevel, player);
        ResourceKey<Biome> biomeKey = serverLevel.getBiome(player.blockPosition()).unwrapKey().orElse(null);
        if (biomeKey != null) {
            radiation += RadiationRegistry.getRadiation(biomeKey, player);
        }

        if (radiation <= 0D) return;

        int interval;
        if (radiation < 10D) {
            interval = 20;
        } else if (radiation < 25D) {
            interval = 10;
        } else {
            interval = 4;
        }

        if (player.tickCount % interval != 0) return;

        // 3. Jouer l'unique son
        CNSoundEvents.GEIGER_LOW.play(serverLevel, null, player.getX(), player.getY(), player.getZ(), 1.0F, 1.0F);
    }
}
