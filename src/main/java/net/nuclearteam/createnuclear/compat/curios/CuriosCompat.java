package net.nuclearteam.createnuclear.compat.curios;

import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import top.theillusivec4.curios.api.CuriosApi;

/**
 * Access to the Curios slots. Only call it behind {@code Mods.CURIOS.isLoaded()}: this class
 * references the Curios API, which is missing when the mod is not installed.
 */
public final class CuriosCompat {
    private CuriosCompat() {}

    /**
     * Works on both sides: Curios syncs the slots to the client.
     *
     * @return true if an item of this tag is in an active Curios slot of the entity, whatever the slot
     */
    public static boolean isEquipped(LivingEntity entity, TagKey<Item> tag) {
        return CuriosApi.getCuriosInventory(entity)
                .map(curios -> curios.isEquipped(stack -> stack.is(tag)))
                .orElse(false);
    }
}
