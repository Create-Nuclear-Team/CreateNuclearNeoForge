package net.nuclearteam.createnuclear.content.contraptions.irradiated.endcrystal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.feature.SpikeFeature;
import net.nuclearteam.createnuclear.CNEntityType;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.List;
import java.util.Optional;

/**
 * Irradiated End Crystal: a static, GeckoLib-animated entity used to summon the irradiated dragon.
 * <p>
 * Only players can damage it. When destroyed it plays {@code shatter} and is discarded once the
 * animation is over. During the summoning sequence (see {@link IrradiatedDragonSummoning}) it plays
 * {@code activate}, beams at the sky, then at each obsidian tower while it is rebuilt, then shatters.
 * <p>
 * Tower crystals are put on the towers by the sequence: they heal the irradiated dragon, which drives
 * their beam (see {@link #healBeamAt}).
 * <p>
 * GeckoLib instruction keyframes ({@code beam}, {@code shatter}) are only fired client-side, so all
 * gameplay timings are driven by server ticks matching the animation file; the keyframes are only used
 * for client-side cosmetics.
 */
public class IrradiatedEndCrystal extends Entity implements GeoEntity {

    public static final String CONTROLLER = "main";
    public static final String ANIM_ACTIVATE = "activate";
    public static final String ANIM_SHATTER = "shatter";

    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.irradiated_end_crystal.idle");
    private static final RawAnimation ACTIVATE = RawAnimation.begin().thenPlay("animation.irradiated_end_crystal.activate");
    private static final RawAnimation SHATTER = RawAnimation.begin().thenPlayAndHold("animation.irradiated_end_crystal.shatter");

    /** "beam" keyframe of the activate animation (2.0833 s). */
    public static final int BEAM_TICK = 42;
    /** Length of the activate animation (3 s), after which the crystal goes back to idle while beaming. */
    public static final int ACTIVATE_LENGTH = 60;
    /** "shatter" keyframe of the shatter animation (0.2917 s). */
    public static final int SHATTER_BURST_TICK = 6;
    /** Length of the shatter animation (0.6 s). */
    public static final int SHATTER_LENGTH = 12;

    /** Height (in blocks) of the floating crystal, used as beam origin. Matches the "floating" bone pivot. */
    public static final float CRYSTAL_HEIGHT = 16f / 16f;

    private static final EntityDataAccessor<Optional<BlockPos>> BEAM_TARGET =
        SynchedEntityData.defineId(IrradiatedEndCrystal.class, EntityDataSerializers.OPTIONAL_BLOCK_POS);

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    /** Ticks since the summoning sequence started, -1 when idle. */
    private int summonTicks = -1;
    /** Center of the exit portal; the beam aims at {@link IrradiatedDragonSummoning#getSummonPoint} above it. */
    @Nullable
    private BlockPos summonCenter;
    /** The leader crystal of a sequence is the one that summons the dragon. */
    private boolean summonLeader;
    /** Ticks since a player destroyed the crystal, -1 when intact. */
    private int shatterTicks = -1;
    /** Placed on top of an obsidian tower: heals the irradiated dragon. */
    private boolean towerCrystal;
    /** Ticks before the heal beam is cleared if the dragon stops refreshing it. */
    private int healBeamTimeout;

    public IrradiatedEndCrystal(EntityType<? extends IrradiatedEndCrystal> type, Level level) {
        super(type, level);
        this.blocksBuilding = true;
        this.setNoGravity(true);
    }

    public IrradiatedEndCrystal(Level level, double x, double y, double z) {
        this(CNEntityType.IRRADIATED_END_CRYSTAL.get(), level);
        this.setPos(x, y, z);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(BEAM_TARGET, Optional.empty());
    }

    // ---------------------------------------------------------------------------------------------
    // Tick
    // ---------------------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel serverLevel))
            return;

        if (towerCrystal)
            tickTower(serverLevel);

        if (summonTicks >= 0) {
            tickSummoning(serverLevel);
        } else if (shatterTicks >= 0) {
            if (shatterTicks == SHATTER_BURST_TICK)
                shatterBurst(serverLevel);
            if (++shatterTicks > SHATTER_LENGTH)
                discard();
        }
    }

    /**
     * Summoning sequence, modeled on {@code DragonRespawnAnimation}: activate, beam at the summon point,
     * beam at each tower while the leader rebuilds it, beam at the summon point again, shatter, dragon.
     */
    private void tickSummoning(ServerLevel level) {
        List<SpikeFeature.EndSpike> towers = IrradiatedDragonSummoning.getTowers(level);
        int towersEnd = IrradiatedDragonSummoning.TOWERS_START_TICK + towers.size() * IrradiatedDragonSummoning.TICKS_PER_TOWER;
        int shatterStart = towersEnd + IrradiatedDragonSummoning.DRAGON_CHARGE_TICKS;

        if (summonTicks == 0) {
            triggerAnim(CONTROLLER, ANIM_ACTIVATE);
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 2.0f, 0.6f);
        } else if ((summonTicks == BEAM_TICK || summonTicks == towersEnd) && summonCenter != null) {
            setBeamTarget(IrradiatedDragonSummoning.getSummonPoint(summonCenter));
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.END_PORTAL_FRAME_FILL, SoundSource.HOSTILE, 2.0f, 0.5f);
        } else if (summonTicks >= IrradiatedDragonSummoning.TOWERS_START_TICK && summonTicks < towersEnd) {
            int elapsed = summonTicks - IrradiatedDragonSummoning.TOWERS_START_TICK;
            SpikeFeature.EndSpike tower = towers.get(elapsed / IrradiatedDragonSummoning.TICKS_PER_TOWER);
            int step = elapsed % IrradiatedDragonSummoning.TICKS_PER_TOWER;
            if (step == 0)
                setBeamTarget(IrradiatedDragonSummoning.getTowerTop(tower));
            else if (step == IrradiatedDragonSummoning.TICKS_PER_TOWER - 1 && summonLeader)
                IrradiatedDragonSummoning.rebuildTower(level, tower);
        } else if (summonTicks == shatterStart) {
            setBeamTarget(null);
            triggerAnim(CONTROLLER, ANIM_SHATTER);
        } else if (summonTicks == shatterStart + SHATTER_BURST_TICK) {
            shatterBurst(level);
        } else if (summonTicks >= shatterStart + SHATTER_LENGTH) {
            if (summonLeader && summonCenter != null)
                IrradiatedDragonSummoning.onSequenceFinished(level, summonCenter);
            discard();
            return;
        }
        summonTicks++;
    }

    private void shatterBurst(ServerLevel level) {
        double y = getY() + CRYSTAL_HEIGHT;
        level.sendParticles(ParticleTypes.EXPLOSION, getX(), y, getZ(), 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.END_ROD, getX(), y, getZ(), 30, 0.4, 0.4, 0.4, 0.15);
        level.playSound(null, getX(), y, getZ(), SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 1.5f, 0.6f);
    }

    /**
     * Starts the summoning sequence on this crystal.
     *
     * @param center portal center the beam aims at
     * @param leader whether this crystal summons the dragon at the end of the sequence
     */
    public void startSummoning(BlockPos center, boolean leader) {
        this.summonCenter = center.immutable();
        this.summonLeader = leader;
        this.summonTicks = 0;
    }

    public boolean isBusy() {
        return summonTicks >= 0 || shatterTicks >= 0;
    }

    // ---------------------------------------------------------------------------------------------
    // Tower crystal
    // ---------------------------------------------------------------------------------------------

    public boolean isTowerCrystal() {
        return towerCrystal;
    }

    public void setTowerCrystal(boolean towerCrystal) {
        this.towerCrystal = towerCrystal;
    }

    /** Called every tick by the dragon this crystal heals; the beam goes away a few ticks after the last call. */
    public void healBeamAt(BlockPos target) {
        setBeamTarget(target);
        healBeamTimeout = 5;
    }

    private void tickTower(ServerLevel level) {
        if (healBeamTimeout > 0 && --healBeamTimeout == 0)
            setBeamTarget(null);
        // A vanilla respawn rebuilt this tower and put its own crystal here: leave it the spot.
        if (tickCount % 20 == 0 && !isBusy()
            && !level.getEntitiesOfClass(EndCrystal.class, getBoundingBox().inflate(1.0)).isEmpty())
            discard();
    }

    // ---------------------------------------------------------------------------------------------
    // Damage
    // ---------------------------------------------------------------------------------------------

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return !(source.getEntity() instanceof Player) || super.isInvulnerableTo(source);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (isInvulnerableTo(source))
            return false;
        if (isRemoved() || isBusy())
            return false;
        if (!level().isClientSide) {
            shatterTicks = 0;
            setBeamTarget(null);
            triggerAnim(CONTROLLER, ANIM_SHATTER);
        }
        return true;
    }

    @Override
    public void kill() {
        discard();
    }

    // ---------------------------------------------------------------------------------------------
    // Beam
    // ---------------------------------------------------------------------------------------------

    public void setBeamTarget(@Nullable BlockPos target) {
        entityData.set(BEAM_TARGET, Optional.ofNullable(target));
    }

    @Nullable
    public BlockPos getBeamTarget() {
        return entityData.get(BEAM_TARGET).orElse(null);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return super.shouldRenderAtSqrDistance(distance) || getBeamTarget() != null;
    }

    // ---------------------------------------------------------------------------------------------
    // Save
    // ---------------------------------------------------------------------------------------------

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (summonTicks >= 0 && summonCenter != null) {
            tag.putInt("SummonTicks", summonTicks);
            tag.put("SummonCenter", NbtUtils.writeBlockPos(summonCenter));
            tag.putBoolean("SummonLeader", summonLeader);
        }
        if (shatterTicks >= 0)
            tag.putInt("ShatterTicks", shatterTicks);
        if (towerCrystal)
            tag.putBoolean("Tower", true);
        BlockPos beam = getBeamTarget();
        // The heal beam of a tower crystal is driven by the dragon, it is not saved.
        if (beam != null && !towerCrystal)
            tag.put("BeamTarget", NbtUtils.writeBlockPos(beam));
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("SummonTicks")) {
            summonTicks = tag.getInt("SummonTicks");
            summonCenter = NbtUtils.readBlockPos(tag, "SummonCenter").orElse(null);
            summonLeader = tag.getBoolean("SummonLeader");
            if (summonCenter == null)
                summonTicks = -1;
        }
        if (tag.contains("ShatterTicks"))
            shatterTicks = tag.getInt("ShatterTicks");
        towerCrystal = tag.getBoolean("Tower");
        NbtUtils.readBlockPos(tag, "BeamTarget").ifPresent(this::setBeamTarget);
    }

    // ---------------------------------------------------------------------------------------------
    // GeckoLib
    // ---------------------------------------------------------------------------------------------

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, CONTROLLER, 0, state -> state.setAndContinue(IDLE))
            .triggerableAnim(ANIM_ACTIVATE, ACTIVATE)
            .triggerableAnim(ANIM_SHATTER, SHATTER)
            .setCustomInstructionKeyframeHandler(event -> {
                // Client-side cosmetics only: gameplay timings are driven by the server (see tick()).
                String instructions = event.getKeyframeData().getInstructions();
                if (instructions.contains("beam"))
                    spawnClientParticles(ParticleTypes.END_ROD, 12);
                else if (instructions.contains("shatter"))
                    spawnClientParticles(ParticleTypes.PORTAL, 40);
            }));
    }

    private void spawnClientParticles(net.minecraft.core.particles.SimpleParticleType type, int count) {
        Level level = level();
        if (!level.isClientSide)
            return;
        double y = getY() + CRYSTAL_HEIGHT;
        for (int i = 0; i < count; i++) {
            level.addParticle(type, getX(), y, getZ(),
                (random.nextDouble() - 0.5) * 0.5, (random.nextDouble() - 0.5) * 0.5, (random.nextDouble() - 0.5) * 0.5);
        }
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
