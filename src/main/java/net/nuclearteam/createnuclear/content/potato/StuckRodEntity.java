package net.nuclearteam.createnuclear.content.potato;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.nuclearteam.createnuclear.CNEntityType;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Purely visual rod planted where a potato cannon rod projectile hit (see {@link StuckRodHandler}): in a
 * block, or in an entity it then follows. Disappears after {@link #LIFETIME} ticks and is never saved.
 * <p>
 * For an entity, the offset and the direction are stored in the target's body frame (rotated by its body
 * yaw), so the rod turns with it. The client recomputes the position from the target every frame (see
 * {@link StuckRodRenderer}): no movement packets are needed.
 * <p>
 * Client side, a rod planted in a living entity is then anchored to a cube of its model by
 * {@link StuckRodLayer}, which renders it so it follows the animations. The hitbox placement above is only
 * the fallback for models the layer cannot read.
 */
public class StuckRodEntity extends Entity {

    /** 5 seconds. */
    public static final int LIFETIME = 100;
    /** Approximate half length of the rendered rod (ground item display, diagonal sprite). */
    private static final double HALF_LENGTH = 0.3;
    /** How deep the tip goes into the block or the entity. */
    private static final double EMBED_DEPTH = 0.2;

    private static final EntityDataAccessor<ItemStack> ITEM =
        SynchedEntityData.defineId(StuckRodEntity.class, EntityDataSerializers.ITEM_STACK);
    /** Id of the entity the rod is planted in, -1 for a block. */
    private static final EntityDataAccessor<Integer> TARGET =
        SynchedEntityData.defineId(StuckRodEntity.class, EntityDataSerializers.INT);
    /** Rod center relative to the target position, in its body frame. Unused for a block. */
    private static final EntityDataAccessor<Vector3f> OFFSET =
        SynchedEntityData.defineId(StuckRodEntity.class, EntityDataSerializers.VECTOR3);
    /** Direction the rod points to (its flight direction): world for a block, target body frame otherwise. */
    private static final EntityDataAccessor<Vector3f> DIRECTION =
        SynchedEntityData.defineId(StuckRodEntity.class, EntityDataSerializers.VECTOR3);

    /** Client only: rods planted in each entity, by target id (see {@link #getClientRods}). */
    private static final Map<Integer, List<StuckRodEntity>> CLIENT_RODS = new HashMap<>();

    /** Client only: where the rod is anchored in the target's model, filled by {@link StuckRodLayer}. */
    public final ModelAnchor anchor = new ModelAnchor();
    /** Client only: whether the rod is in {@link #CLIENT_RODS}. */
    private boolean clientRegistered;

    public StuckRodEntity(EntityType<? extends StuckRodEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    /**
     * @param hit       point where the rod enters the block
     * @param direction normalized flight direction
     */
    public static void plantInBlock(ServerLevel level, ItemStack stack, Vec3 hit, Vec3 direction) {
        StuckRodEntity rod = create(level, stack);
        if (rod == null)
            return;
        Vec3 center = rodCenter(hit, direction);
        rod.setPos(center.x, center.y, center.z);
        rod.entityData.set(DIRECTION, direction.toVector3f());
        level.addFreshEntity(rod);
    }

    /**
     * @param hit       point where the rod enters the entity's hitbox
     * @param direction normalized flight direction
     */
    public static void plantInEntity(ServerLevel level, ItemStack stack, Entity target, Vec3 hit, Vec3 direction) {
        StuckRodEntity rod = create(level, stack);
        if (rod == null)
            return;
        Vec3 center = rodCenter(hit, direction);
        float yaw = bodyYaw(target, 1.0f);
        rod.setPos(center.x, center.y, center.z);
        rod.entityData.set(TARGET, target.getId());
        rod.entityData.set(OFFSET, toBodyFrame(center.subtract(target.position()), yaw).toVector3f());
        rod.entityData.set(DIRECTION, toBodyFrame(direction, yaw).toVector3f());
        level.addFreshEntity(rod);
    }

    @Nullable
    private static StuckRodEntity create(ServerLevel level, ItemStack stack) {
        StuckRodEntity rod = CNEntityType.STUCK_ROD.create(level);
        if (rod != null)
            rod.entityData.set(ITEM, stack.copyWithCount(1));
        return rod;
    }

    /** Pulls the rod back so that only its tip is inside. */
    public static Vec3 rodCenter(Vec3 hit, Vec3 direction) {
        return hit.add(direction.scale(EMBED_DEPTH - HALF_LENGTH));
    }

    /** Inverse of {@link #rodCenter}: where the rod enters the surface. */
    public static Vec3 entryPoint(Vec3 center, Vec3 direction) {
        return center.subtract(direction.scale(EMBED_DEPTH - HALF_LENGTH));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(ITEM, ItemStack.EMPTY);
        builder.define(TARGET, -1);
        builder.define(OFFSET, new Vector3f());
        builder.define(DIRECTION, new Vector3f(0, -1, 0));
    }

    @Override
    public void tick() {
        super.tick();
        boolean server = !level().isClientSide;
        if (server && tickCount >= LIFETIME) {
            discard();
            return;
        }
        if (!isAttached())
            return;
        if (!server && !clientRegistered) {
            CLIENT_RODS.computeIfAbsent(entityData.get(TARGET), id -> new ArrayList<>()).add(this);
            clientRegistered = true;
        }
        Entity target = getTarget();
        if (target == null || !target.isAlive()) {
            // Target dead or gone: the rod goes with it (on the client the target may just not be known yet).
            if (server)
                discard();
            return;
        }
        Vec3 pos = getAttachedPosition(target, 1.0f);
        setPos(pos.x, pos.y, pos.z);
    }

    @Override
    public void onClientRemoval() {
        super.onClientRemoval();
        List<StuckRodEntity> rods = CLIENT_RODS.get(entityData.get(TARGET));
        if (rods != null) {
            rods.remove(this);
            if (rods.isEmpty())
                CLIENT_RODS.remove(entityData.get(TARGET));
        }
    }

    /** Client only: rods currently planted in {@code target}. */
    public static List<StuckRodEntity> getClientRods(Entity target) {
        List<StuckRodEntity> rods = CLIENT_RODS.get(target.getId());
        if (rods == null)
            return List.of();
        rods.removeIf(rod -> rod.isRemoved() || rod.getTarget() != target);
        return rods;
    }

    public ItemStack getItem() {
        return entityData.get(ITEM);
    }

    public boolean isAttached() {
        return entityData.get(TARGET) >= 0;
    }

    @Nullable
    public Entity getTarget() {
        int id = entityData.get(TARGET);
        return id < 0 ? null : level().getEntity(id);
    }

    /** Rod center when planted in {@code target}, interpolated. */
    public Vec3 getAttachedPosition(Entity target, float partialTick) {
        Vec3 offset = new Vec3(entityData.get(OFFSET));
        return target.getPosition(partialTick).add(toWorld(offset, bodyYaw(target, partialTick)));
    }

    /** World direction the rod points to, interpolated. */
    public Vec3 getDirection(float partialTick) {
        Vec3 direction = new Vec3(entityData.get(DIRECTION));
        Entity target = getTarget();
        return target == null ? direction : toWorld(direction, bodyYaw(target, partialTick));
    }

    private static float bodyYaw(Entity entity, float partialTick) {
        if (entity instanceof LivingEntity living)
            return Mth.rotLerp(partialTick, living.yBodyRotO, living.yBodyRot);
        return entity.getViewYRot(partialTick);
    }

    private static Vec3 toBodyFrame(Vec3 world, float yaw) {
        return world.yRot(yaw * Mth.DEG_TO_RAD);
    }

    private static Vec3 toWorld(Vec3 local, float yaw) {
        return local.yRot(-yaw * Mth.DEG_TO_RAD);
    }

    /**
     * Client only: cube of the target's model the rod is planted in. The point and direction are in the
     * cube's part space, so the rod follows the part when it is animated.
     */
    public static final class ModelAnchor {
        public enum State { UNKNOWN, RESOLVED, UNSUPPORTED }

        public State state = State.UNKNOWN;
        /** Root part, path and cube index, see {@code StuckRodLayer}. */
        @Nullable
        public String cubeKey;
        public final Vector3f point = new Vector3f();
        public final Vector3f direction = new Vector3f();
    }

    // ---------------------------------------------------------------------------------------------
    // Not interactive, not saved
    // ---------------------------------------------------------------------------------------------

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
