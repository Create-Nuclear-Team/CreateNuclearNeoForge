package net.nuclearteam.createnuclear.content.potato;

import com.simibubi.create.content.equipment.potatoCannon.PotatoProjectileEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.nuclearteam.createnuclear.CNItems;
import net.nuclearteam.createnuclear.CreateNuclear;

/**
 * Plants a {@link StuckRodEntity} where a rod fired by the potato cannon hits.
 * <p>
 * Create's hit actions do not know the projectile, so its flight direction is unknown there: the NeoForge
 * impact event gives the projectile itself. It fires before Create handles the hit, which still happens
 * as usual (the event is not canceled).
 */
@EventBusSubscriber(modid = CreateNuclear.MOD_ID)
public final class StuckRodHandler {

    /** How far ahead the flight ray is extended to find where it enters the target's hitbox. */
    private static final double ENTITY_RAY_EXTRA = 2.0;

    private StuckRodHandler() {}

    public static boolean plantsOnHit(ItemStack stack) {
        return stack.is(CNItems.URANIUM_ROD.get());
    }

    @SubscribeEvent
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof PotatoProjectileEntity projectile))
            return;
        if (!(projectile.level() instanceof ServerLevel level))
            return;
        ItemStack stack = projectile.getItem();
        if (!plantsOnHit(stack))
            return;
        Vec3 motion = projectile.getDeltaMovement();
        if (motion.lengthSqr() < 1.0E-6)
            return;
        Vec3 direction = motion.normalize();

        HitResult hit = event.getRayTraceResult();
        if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
            StuckRodEntity.plantInBlock(level, stack, blockHit.getLocation(), direction);
        } else if (hit instanceof EntityHitResult entityHit) {
            Entity target = entityHit.getEntity();
            // Endermen dodge potato cannon projectiles.
            if (!(target instanceof LivingEntity) || !target.isAlive() || target.getType() == EntityType.ENDERMAN)
                return;
            // EntityHitResult only holds the target's feet position: find where the flight ray enters its hitbox.
            Vec3 start = projectile.position();
            Vec3 end = start.add(direction.scale(motion.length() + ENTITY_RAY_EXTRA));
            Vec3 entry = target.getBoundingBox().clip(start, end)
                .orElseGet(() -> target.getBoundingBox().getCenter());
            StuckRodEntity.plantInEntity(level, stack, target, entry, direction);
        }
    }
}
