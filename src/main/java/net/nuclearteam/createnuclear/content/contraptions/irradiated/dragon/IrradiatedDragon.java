package net.nuclearteam.createnuclear.content.contraptions.irradiated.dragon;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.nuclearteam.createnuclear.CNEffects;
import net.nuclearteam.createnuclear.content.contraptions.irradiated.endcrystal.IrradiatedDragonSummoning;
import net.nuclearteam.createnuclear.content.contraptions.irradiated.endcrystal.IrradiatedEndCrystal;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * Irradiated dragon boss, summoned by 4 irradiated end crystals on the exit portal
 * (see {@code IrradiatedDragonSummoning}).
 * <ul>
 *     <li>3 phases (100 / 66 / 33 % health): model and texture change at the {@code mutate} marker of
 *     {@code phase_transition}.</li>
 *     <li>Boss bar, phase 3 radiation aura (2 blocks), 5 attacks timed on the animation markers.</li>
 *     <li>Arrival: spawns flying above the portal, glides to a landing spot, lands, then fights on the ground.
 *     There is no in-fight flight AI.</li>
 *     <li>Healed by the nearest tower crystal, like the vanilla dragon (see {@link #tickCrystalHealing}).</li>
 *     <li>The exit portal stays closed while it is alive (see {@link #remove}).</li>
 * </ul>
 * GeckoLib instruction keyframes are only fired client-side: gameplay timings are driven by server ticks
 * matching the animation file, the keyframes only drive cosmetics (see {@link #handleInstruction}).
 */
public class IrradiatedDragon extends Monster implements GeoEntity {
    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(IrradiatedDragon.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> FLYING = SynchedEntityData.defineId(IrradiatedDragon.class, EntityDataSerializers.BOOLEAN);

    public static final String CONTROLLER_MOVEMENT = "movement";
    public static final String CONTROLLER_ACTION = "action";

    private static final String P = "animation.irradiated_dragon.";
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop(P + "idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop(P + "walk");
    private static final RawAnimation FLY = RawAnimation.begin().thenLoop(P + "fly");
    private static final RawAnimation HOVER = RawAnimation.begin().thenLoop(P + "hover");
    private static final RawAnimation DEATH = RawAnimation.begin().thenPlayAndHold(P + "death");

    private static final DustParticleOptions NUCLEAR_DUST = new DustParticleOptions(new Vector3f(0.0f, 254.0f / 255.0f, 4.0f / 255.0f), 2.5f);
    /** death lasts 5 s, plus a small margin. */
    private static final int DEATH_DURATION_TICKS = 110;
    /** phase_transition: "mutate" marker at 2.2 s. */
    private static final int MUTATE_DELAY_TICKS = 44;
    /** Arrival glide speed, in blocks per tick. */
    private static final double ARRIVAL_SPEED = 0.5;
    /** Safety net: land anyway if the landing spot cannot be reached. */
    private static final int ARRIVAL_TIMEOUT_TICKS = 400;
    /**
     * Range in which a tower crystal can heal the dragon. The dragon fights on the ground while towers are
     * ~42 blocks away from the portal and up to ~40 blocks high, so unlike vanilla (32) it covers the island.
     */
    private static final double CRYSTAL_HEAL_RANGE = 128.0;
    /** Vanilla heals 1 HP every 10 ticks. */
    private static final int CRYSTAL_HEAL_INTERVAL = 10;
    private static final float CRYSTAL_HEAL_AMOUNT = 1.0f;

    public enum Attack {
        NONE("", 0), BREATH("breath", 48), FALLOUT("fallout", 36), SHOCKWAVE("slam", 44), SUMMON("summon", 52), BITE("bite", 16);

        final String anim;
        final int duration;

        Attack(String anim, int duration) {
            this.anim = anim;
            this.duration = duration;
        }
    }

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final ServerBossEvent bossEvent = new ServerBossEvent(this.getDisplayName(), BossEvent.BossBarColor.GREEN, BossEvent.BossBarOverlay.NOTCHED_6);
    private final List<Vec3> falloutImpacts = new ArrayList<>();
    private int falloutTimer;
    private Attack currentAttack = Attack.NONE;
    private int attackTick;
    private int pendingPhase;
    private int phaseTimer;
    private boolean breathing;
    /** Where the dragon lands at the end of its arrival, null once landed. */
    @Nullable
    private Vec3 landingSpot;
    private int arrivalTicks;
    /** Tower crystal currently healing the dragon. */
    @Nullable
    private IrradiatedEndCrystal healingCrystal;

    public IrradiatedDragon(EntityType<? extends IrradiatedDragon> type, Level level) {
        super(type, level);
        this.xpReward = 500;
        this.noCulling = true;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
            .add(Attributes.MAX_HEALTH, 400.0)
            .add(Attributes.ATTACK_DAMAGE, 12.0)
            .add(Attributes.MOVEMENT_SPEED, 0.25)
            .add(Attributes.FLYING_SPEED, 0.6)
            .add(Attributes.FOLLOW_RANGE, 64.0)
            .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
            .add(Attributes.STEP_HEIGHT, 1.5);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(PHASE, 1);
        builder.define(FLYING, false);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(2, new DragonAttackGoal(this));
        this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 32.0f));
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, false));
    }

    // ---------------------------------------------------------------------------------------------
    // State
    // ---------------------------------------------------------------------------------------------

    public int getPhase() {
        return this.entityData.get(PHASE);
    }

    public boolean isFlyingBoss() {
        return this.entityData.get(FLYING);
    }

    public void setFlying(boolean flying) {
        this.entityData.set(FLYING, flying);
        this.setNoGravity(flying);
    }

    public void takeOff() {
        this.triggerAnim(CONTROLLER_ACTION, "takeoff");
        this.setFlying(true);
    }

    public void land() {
        this.triggerAnim(CONTROLLER_ACTION, "land");
        this.setFlying(false);
    }

    /**
     * Makes the dragon arrive flying and glide to {@code spot} before landing. Call before adding it to the level.
     */
    public void startArrival(Vec3 spot) {
        this.landingSpot = spot;
        this.arrivalTicks = 0;
        this.setFlying(true);
    }

    public boolean isArriving() {
        return this.landingSpot != null;
    }

    public boolean isAttacking() {
        return this.currentAttack != Attack.NONE;
    }

    public void startAttack(Attack attack) {
        if (attack == Attack.NONE || this.isAttacking() || this.pendingPhase != 0 || this.isArriving())
            return;
        this.currentAttack = attack;
        this.attackTick = 0;
        this.getNavigation().stop();
        this.triggerAnim(CONTROLLER_ACTION, attack.anim);
    }

    protected Holder<MobEffect> radiation() {
        return CNEffects.RADIATION;
    }

    /** No hostile irradiated mob exists yet: vanilla placeholders. */
    protected List<EntityType<? extends Mob>> minionTypes() {
        return List.of(EntityType.SPIDER, EntityType.SKELETON);
    }

    private void irradiate(LivingEntity target, int ticks, int amplifier) {
        target.addEffect(new MobEffectInstance(this.radiation(), ticks, amplifier), this);
    }

    // ---------------------------------------------------------------------------------------------
    // Tick
    // ---------------------------------------------------------------------------------------------

    @Override
    public void aiStep() {
        if (!this.level().isClientSide() && this.landingSpot != null && this.isAlive())
            this.tickArrival();
        super.aiStep();
        if (this.level().isClientSide()) {
            if (this.breathing)
                this.spawnBreathParticles();
            return;
        }
        this.updatePhase();
        if (this.isAlive())
            this.tickCrystalHealing();
        this.tickAttack();
        this.tickFallout();
        if (this.getPhase() >= 3 && this.tickCount % 20 == 0)
            this.radiationAura();
        this.bossEvent.setProgress(this.getHealth() / this.getMaxHealth());
    }

    /** Glides towards the landing spot, then lands. */
    private void tickArrival() {
        Vec3 spot = this.landingSpot;
        Vec3 toSpot = spot.subtract(this.position());
        boolean blocked = this.arrivalTicks > 20 && (this.onGround() || this.horizontalCollision);
        if (toSpot.lengthSqr() < 1.0 || blocked || ++this.arrivalTicks > ARRIVAL_TIMEOUT_TICKS) {
            this.landingSpot = null;
            this.setDeltaMovement(Vec3.ZERO);
            this.land();
            this.playSound(SoundEvents.ENDER_DRAGON_GROWL, 5.0f, 0.6f);
            return;
        }
        Vec3 motion = toSpot.length() > ARRIVAL_SPEED ? toSpot.normalize().scale(ARRIVAL_SPEED) : toSpot;
        this.setDeltaMovement(motion);
        if (motion.horizontalDistanceSqr() > 1.0E-4) {
            float yaw = (float) (Mth.atan2(motion.z, motion.x) * Mth.RAD_TO_DEG) - 90.0f;
            this.setYRot(yaw);
            this.yBodyRot = yaw;
            this.yHeadRot = yaw;
        }
    }

    /** Every 10 ticks, picks the nearest tower crystal and heals from it; its beam follows the dragon. */
    private void tickCrystalHealing() {
        if (this.healingCrystal != null && (this.healingCrystal.isRemoved() || this.healingCrystal.isBusy()))
            this.healingCrystal = null;
        if (this.tickCount % CRYSTAL_HEAL_INTERVAL == 0) {
            this.healingCrystal = this.findNearestTowerCrystal();
            if (this.healingCrystal != null)
                this.heal(CRYSTAL_HEAL_AMOUNT);
        }
        if (this.healingCrystal != null)
            this.healingCrystal.healBeamAt(BlockPos.containing(this.getX(), this.getY() + this.getBbHeight() / 2.0, this.getZ()));
    }

    @Nullable
    private IrradiatedEndCrystal findNearestTowerCrystal() {
        IrradiatedEndCrystal nearest = null;
        double nearestDist = Double.MAX_VALUE;
        for (IrradiatedEndCrystal crystal : this.level().getEntitiesOfClass(IrradiatedEndCrystal.class,
            this.getBoundingBox().inflate(CRYSTAL_HEAL_RANGE), c -> c.isTowerCrystal() && !c.isBusy())) {
            double dist = crystal.distanceToSqr(this);
            if (dist < nearestDist) {
                nearest = crystal;
                nearestDist = dist;
            }
        }
        return nearest;
    }

    private void updatePhase() {
        if (this.isDeadOrDying())
            return;
        float ratio = this.getHealth() / this.getMaxHealth();
        int target = ratio > 0.66f ? 1 : (ratio > 0.33f ? 2 : 3);
        if (target > this.getPhase() && this.pendingPhase == 0 && !this.isAttacking()) {
            this.pendingPhase = target;
            this.phaseTimer = MUTATE_DELAY_TICKS;
            this.getNavigation().stop();
            this.triggerAnim(CONTROLLER_ACTION, "phase_transition");
        }
        if (this.pendingPhase != 0 && --this.phaseTimer <= 0) {
            this.entityData.set(PHASE, this.pendingPhase);
            this.pendingPhase = 0;
        }
    }

    public boolean isBusy() {
        return this.isAttacking() || this.pendingPhase != 0 || this.isArriving();
    }

    private void tickAttack() {
        if (this.currentAttack == Attack.NONE)
            return;
        this.attackTick++;
        switch (this.currentAttack) {
            case BREATH -> {
                if (this.attackTick >= 16 && this.attackTick <= 40 && this.attackTick % 4 == 0)
                    this.breathTick();
            }
            case FALLOUT -> {
                if (this.attackTick == 15)
                    this.startFallout();
            }
            case SHOCKWAVE -> {
                if (this.attackTick == 20)
                    this.shockwave();
            }
            case SUMMON -> {
                if (this.attackTick == 24)
                    this.summonMinions();
            }
            case BITE -> {
                if (this.attackTick == 8)
                    this.bite();
            }
            default -> {
            }
        }
        if (this.attackTick >= this.currentAttack.duration)
            this.currentAttack = Attack.NONE;
    }

    // ---------------------------------------------------------------------------------------------
    // Attacks
    // ---------------------------------------------------------------------------------------------

    /** Radioactive breath: a cone in front of the head, leaves an irradiated puddle where it ends. */
    private void breathTick() {
        Vec3 look = this.getViewVector(1.0f);
        Vec3 start = this.getEyePosition().add(look.scale(8.0));
        Vec3 end = start;
        for (int i = 1; i <= 12; i++) {
            Vec3 point = start.add(look.scale(i * 1.5));
            end = point;
            for (LivingEntity target : this.level().getEntitiesOfClass(LivingEntity.class, new AABB(point, point).inflate(1.5), e -> e != this)) {
                target.hurt(this.damageSources().mobAttack(this), 4.0f);
                this.irradiate(target, 200, 1);
            }
            if (!this.level().getBlockState(BlockPos.containing(point)).isAir())
                break;
        }
        if (this.attackTick % 8 == 0) {
            AreaEffectCloud cloud = new AreaEffectCloud(this.level(), end.x, end.y, end.z);
            cloud.setOwner(this);
            cloud.setRadius(3.0f);
            cloud.setDuration(200);
            cloud.setParticle(NUCLEAR_DUST);
            cloud.addEffect(new MobEffectInstance(this.radiation(), 100, 0));
            this.level().addFreshEntity(cloud);
        }
    }

    /** Fallout: debris targeted around nearby players, marked by green dust, falls 1.5 s later. */
    private void startFallout() {
        this.falloutImpacts.clear();
        for (Player player : this.level().getEntitiesOfClass(Player.class, this.getBoundingBox().inflate(32.0))) {
            for (int i = 0; i < 3; i++) {
                double dx = (this.random.nextDouble() - 0.5) * 10.0;
                double dz = (this.random.nextDouble() - 0.5) * 10.0;
                this.falloutImpacts.add(new Vec3(player.getX() + dx, player.getY(), player.getZ() + dz));
            }
        }
        this.falloutTimer = 30;
    }

    private void tickFallout() {
        if (this.falloutImpacts.isEmpty() || !(this.level() instanceof ServerLevel server))
            return;
        this.falloutTimer--;
        if (this.falloutTimer % 5 == 0) {
            for (Vec3 impact : this.falloutImpacts)
                server.sendParticles(NUCLEAR_DUST, impact.x, impact.y + 0.2, impact.z, 12, 1.0, 0.1, 1.0, 0.0);
        }
        if (this.falloutTimer > 0)
            return;
        for (Vec3 impact : this.falloutImpacts) {
            server.sendParticles(ParticleTypes.EXPLOSION, impact.x, impact.y + 0.5, impact.z, 1, 0.0, 0.0, 0.0, 0.0);
            server.sendParticles(NUCLEAR_DUST, impact.x, impact.y + 0.5, impact.z, 40, 1.2, 0.6, 1.2, 0.1);
            for (LivingEntity target : this.level().getEntitiesOfClass(LivingEntity.class, new AABB(impact, impact).inflate(2.0), e -> e != this)) {
                target.hurt(this.damageSources().mobAttack(this), 8.0f);
                this.irradiate(target, 160, 0);
            }
        }
        this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 2.0f, 0.7f);
        this.falloutImpacts.clear();
    }

    /** Shockwave: pushes back and irradiates everything within 12 blocks. */
    private void shockwave() {
        for (LivingEntity target : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(12.0), e -> e != this)) {
            Vec3 push = target.position().subtract(this.position()).multiply(1.0, 0.0, 1.0).normalize().scale(2.5);
            target.push(push.x, 0.6, push.z);
            target.hurtMarked = true;
            target.hurt(this.damageSources().mobAttack(this), 10.0f);
            this.irradiate(target, 160, 0);
        }
        if (this.level() instanceof ServerLevel server) {
            for (int i = 0; i < 48; i++) {
                double angle = i * Math.PI * 2.0 / 48.0;
                server.sendParticles(NUCLEAR_DUST, this.getX() + Math.cos(angle) * 6.0, this.getY() + 0.3, this.getZ() + Math.sin(angle) * 6.0, 4, 0.3, 0.1, 0.3, 0.0);
            }
        }
        this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 3.0f, 0.5f);
    }

    private void summonMinions() {
        if (!(this.level() instanceof ServerLevel server))
            return;
        List<EntityType<? extends Mob>> types = this.minionTypes();
        int count = 1 + this.getPhase();
        for (int i = 0; i < count; i++) {
            Mob mob = types.get(this.random.nextInt(types.size())).create(server);
            if (mob == null)
                continue;
            double angle = this.random.nextDouble() * Math.PI * 2.0;
            double x = this.getX() + Math.cos(angle) * 8.0;
            double z = this.getZ() + Math.sin(angle) * 8.0;
            mob.moveTo(x, this.getY(), z, this.random.nextFloat() * 360.0f, 0.0f);
            mob.finalizeSpawn(server, server.getCurrentDifficultyAt(mob.blockPosition()), MobSpawnType.MOB_SUMMONED, null);
            server.addFreshEntity(mob);
            server.sendParticles(NUCLEAR_DUST, x, this.getY() + 1.0, z, 30, 0.5, 1.0, 0.5, 0.05);
        }
    }

    private void bite() {
        LivingEntity target = this.getTarget();
        if (target != null && this.distanceToSqr(target) < 64.0) {
            target.hurt(this.damageSources().mobAttack(this), (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE));
            if (this.getPhase() >= 2)
                this.irradiate(target, 100, 0);
        }
    }

    /** Phase 3 aura: 2 blocks around the hitbox, Radiation I, no contact needed. */
    private void radiationAura() {
        for (Player player : this.level().getEntitiesOfClass(Player.class, this.getBoundingBox().inflate(2.0)))
            this.irradiate(player, 100, 0);
    }

    // ---------------------------------------------------------------------------------------------
    // Client cosmetics
    // ---------------------------------------------------------------------------------------------

    private void spawnBreathParticles() {
        Vec3 look = this.getViewVector(1.0f);
        Vec3 start = this.getEyePosition().add(look.scale(8.0));
        for (int i = 0; i < 6; i++) {
            double speed = 0.8 + this.random.nextDouble() * 0.6;
            this.level().addParticle(NUCLEAR_DUST, start.x, start.y, start.z,
                look.x * speed + (this.random.nextDouble() - 0.5) * 0.2, look.y * speed, look.z * speed + (this.random.nextDouble() - 0.5) * 0.2);
        }
    }

    /** Client side: effects synced with the animation markers. */
    private void handleInstruction(String instructions) {
        Level level = this.level();
        if (instructions.contains("breath_start"))
            this.breathing = true;
        if (instructions.contains("breath_stop"))
            this.breathing = false;
        int burst = instructions.contains("burst") || instructions.contains("mutate") ? 120
            : (instructions.contains("fallout") || instructions.contains("shockwave") || instructions.contains("summon") ? 60
            : (instructions.contains("liftoff") || instructions.contains("touchdown") ? 30 : 0));
        for (int i = 0; i < burst; i++) {
            double vx = (this.random.nextDouble() - 0.5) * 1.2;
            double vy = this.random.nextDouble() * (instructions.contains("fallout") ? 1.5 : 0.6);
            double vz = (this.random.nextDouble() - 0.5) * 1.2;
            level.addParticle(NUCLEAR_DUST, this.getX(), this.getY() + 3.0, this.getZ(), vx, vy, vz);
        }
        if (instructions.contains("mutate") || instructions.contains("burst") || instructions.contains("summon"))
            level.playLocalSound(this.getX(), this.getY(), this.getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 5.0f, 0.6f, false);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, CONTROLLER_MOVEMENT, 8, state -> {
            if (this.isDeadOrDying())
                return state.setAndContinue(DEATH);
            if (this.isFlyingBoss())
                return state.setAndContinue(state.isMoving() ? FLY : HOVER);
            return state.setAndContinue(state.isMoving() ? WALK : IDLE);
        }).setCustomInstructionKeyframeHandler(event -> this.handleInstruction(event.getKeyframeData().getInstructions())));

        AnimationController<IrradiatedDragon> action = new AnimationController<>(this, CONTROLLER_ACTION, 4, state -> PlayState.STOP);
        for (String name : new String[] {"takeoff", "land", "breath", "fallout", "slam", "summon", "bite", "phase_transition"})
            action.triggerableAnim(name, RawAnimation.begin().thenPlay(P + name));
        action.setCustomInstructionKeyframeHandler(event -> this.handleInstruction(event.getKeyframeData().getInstructions()));
        controllers.add(action);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }

    // ---------------------------------------------------------------------------------------------
    // Boss behaviour
    // ---------------------------------------------------------------------------------------------

    @Override
    protected void tickDeath() {
        ++this.deathTime;
        if (this.deathTime >= DEATH_DURATION_TICKS && !this.level().isClientSide() && !this.isRemoved()) {
            this.level().broadcastEntityEvent(this, (byte) 60);
            this.remove(Entity.RemovalReason.KILLED);
        }
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        this.bossEvent.addPlayer(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        this.bossEvent.removePlayer(player);
    }

    @Override
    public void setCustomName(@Nullable Component name) {
        super.setCustomName(name);
        this.bossEvent.setName(this.getDisplayName());
    }

    /**
     * Reopens the exit portal when the dragon is gone for good: killed (end of the death animation),
     * {@code /kill}, or discarded. Chunk unloading does not count ({@code shouldDestroy} is false).
     */
    @Override
    public void remove(Entity.RemovalReason reason) {
        super.remove(reason);
        if (reason.shouldDestroy() && this.level() instanceof ServerLevel serverLevel)
            IrradiatedDragonSummoning.onDragonRemoved(serverLevel);
    }

    /** The exit portal is right under the arrival path: never get teleported by it. */
    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return false;
    }

    @Override
    public boolean causeFallDamage(float fallDistance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    protected boolean shouldDespawnInPeaceful() {
        return false;
    }

    // ---------------------------------------------------------------------------------------------
    // Save
    // ---------------------------------------------------------------------------------------------

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Phase", this.getPhase());
        tag.putBoolean("Flying", this.isFlyingBoss());
        if (this.landingSpot != null) {
            CompoundTag spot = new CompoundTag();
            spot.putDouble("X", this.landingSpot.x);
            spot.putDouble("Y", this.landingSpot.y);
            spot.putDouble("Z", this.landingSpot.z);
            tag.put("LandingSpot", spot);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        this.entityData.set(PHASE, Math.max(1, tag.getInt("Phase")));
        this.setFlying(tag.getBoolean("Flying"));
        if (tag.contains("LandingSpot")) {
            CompoundTag spot = tag.getCompound("LandingSpot");
            this.landingSpot = new Vec3(spot.getDouble("X"), spot.getDouble("Y"), spot.getDouble("Z"));
        }
        if (this.hasCustomName())
            this.bossEvent.setName(this.getDisplayName());
    }

    // ---------------------------------------------------------------------------------------------
    // AI
    // ---------------------------------------------------------------------------------------------

    /**
     * Walks to the target and picks an attack every 3 to 5 seconds, among the attacks unlocked by the
     * current phase.
     */
    static class DragonAttackGoal extends Goal {
        /** Distance (squared) under which the dragon stops walking to its target. */
        private static final double STOP_DISTANCE_SQR = 7.0 * 7.0;

        private final IrradiatedDragon dragon;
        private int cooldown = 60;

        DragonAttackGoal(IrradiatedDragon dragon) {
            this.dragon = dragon;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity target = this.dragon.getTarget();
            return target != null && target.isAlive() && !this.dragon.isArriving();
        }

        @Override
        public void stop() {
            this.dragon.getNavigation().stop();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            LivingEntity target = this.dragon.getTarget();
            if (target == null)
                return;
            this.dragon.getLookControl().setLookAt(target, 30.0f, 30.0f);
            double distance = this.dragon.distanceToSqr(target);

            if (this.dragon.isBusy()) {
                this.dragon.getNavigation().stop();
            } else if (!this.dragon.isFlyingBoss() && distance > STOP_DISTANCE_SQR) {
                this.dragon.getMoveControl().setWantedPosition(target.getX(), target.getY(), target.getZ(), 1.0);
            }

            if (this.dragon.isBusy() || --this.cooldown > 0)
                return;
            this.cooldown = 60 + this.dragon.getRandom().nextInt(40);
            int phase = this.dragon.getPhase();
            List<Attack> options = new ArrayList<>();
            options.add(distance < 64.0 ? Attack.BITE : Attack.BREATH);
            options.add(Attack.BREATH);
            if (phase >= 2) {
                options.add(Attack.FALLOUT);
                if (!this.dragon.isFlyingBoss() && distance < 144.0)
                    options.add(Attack.SHOCKWAVE);
            }
            if (phase >= 3 && !this.dragon.isFlyingBoss())
                options.add(Attack.SUMMON);
            this.dragon.startAttack(options.get(this.dragon.getRandom().nextInt(options.size())));
        }
    }
}
