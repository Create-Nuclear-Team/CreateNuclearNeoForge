package net.nuclearteam.createnuclear.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.nuclearteam.createnuclear.CNAttachmentTypes;
import net.nuclearteam.createnuclear.CNEffects;
import net.nuclearteam.createnuclear.CNEntityType;
import net.nuclearteam.createnuclear.CreateNuclear;
import net.nuclearteam.createnuclear.content.radiation.EntityRadiationSource;
import net.nuclearteam.createnuclear.content.radiation.capability.RadiationCapability;
import net.nuclearteam.createnuclear.content.radiation.gas.GasTuning;
import net.nuclearteam.createnuclear.content.contraptions.irradiated.cow.IrradiatedCow;
import net.nuclearteam.createnuclear.infrastructure.config.CNConfigs;
import net.nuclearteam.createnuclear.infrastructure.config.CRadiation;

/**
 * Coverage for the accumulation model ({@link RadiationCapability}): dose packets, conversion of an
 * external Radiation effect, level from the accumulated dose, decay, contagion cap, resistance 1.
 * <p>
 * Each test spawns a pig on the empty platform (no gas, plain biome, no items: no other rate) and calls
 * {@link RadiationCapability#tickRadiation} directly; every check is made within the same game tick, before the
 * world ticks the pig again. Expected values are computed from the live config.
 */
@GameTestHolder(CreateNuclear.MOD_ID)
@PrefixGameTestTemplate(false)
public class RadiationAccumulationGameTest {
    private static final String STRUCTURE = "empty_platform";
    private static final BlockPos PIG_POS = new BlockPos(1, 2, 1);
    private static final double DELTA = 1e-9;

    private static CRadiation config() {
        return CNConfigs.server().radiation;
    }

    private static double dose(Pig pig) {
        return pig.getExistingData(CNAttachmentTypes.RADIATION).map(RadiationCapability::getDose).orElse(0D);
    }

    private static void assertClose(GameTestHelper helper, String what, double expected, double actual) {
        helper.assertTrue(Math.abs(expected - actual) <= DELTA, what + ": expected " + expected + ", got " + actual);
    }

    /** A packet adds to the dose, and the level follows the accumulated dose on the next tick. */
    @GameTest(template = STRUCTURE)
    public void dosePacketSetsTheLevel(GameTestHelper helper) {
        Pig pig = helper.spawn(EntityType.PIG, PIG_POS);
        double amount = config().radiationLevel1.get() + 1; // just above the Radiation II threshold

        RadiationCapability.addDosePacket(pig, amount);
        assertClose(helper, "dose after the packet", amount, dose(pig));

        RadiationCapability.tickRadiation(pig);
        MobEffectInstance effect = pig.getEffect(CNEffects.RADIATION);
        helper.assertTrue(effect != null, "the pig should be irradiated");
        helper.assertTrue(effect.getAmplifier() == config().amplifierLevel1.get(),
                "expected amplifier " + config().amplifierLevel1.get() + ", got " + effect.getAmplifier());
        // No gain this tick, but the decay delay has just been restarted: the dose is unchanged
        assertClose(helper, "dose during the decay delay", amount, dose(pig));
        helper.succeed();
    }

    /** A Radiation effect applied from outside (potion, /effect) becomes a dose packet and is not applied. */
    @GameTest(template = STRUCTURE)
    public void externalEffectBecomesAPacket(GameTestHelper helper) {
        Pig pig = helper.spawn(EntityType.PIG, PIG_POS);

        boolean applied = pig.addEffect(new MobEffectInstance(CNEffects.RADIATION, 900, 0)); // potion: 45 s, level I
        helper.assertFalse(applied, "the effect itself must not be applied");
        // Level I: raised to the no-effect threshold first, then the margin of the duration on top
        assertClose(helper, "dose from the potion",
                config().radiationLevel0.get() + 45 * config().effectDosePerSecond.get(), dose(pig));

        // A level II potion (half the duration) must give more than level I: threshold of level II + its margin
        Pig other = helper.spawn(EntityType.PIG, PIG_POS.east(2));
        other.addEffect(new MobEffectInstance(CNEffects.RADIATION, 410, 1));
        assertClose(helper, "dose from the level II potion",
                config().radiationLevel1.get() + 20 * config().effectDosePerSecond.get(), dose(other));
        helper.assertTrue(dose(other) > dose(pig), "level II must give more than level I");

        // A second application (another potion, a lingering cloud) only adds its margin, not the threshold again
        double before = dose(other);
        other.addEffect(new MobEffectInstance(CNEffects.RADIATION, 410 / 4, 1)); // lingering cloud: duration / 4
        assertClose(helper, "second application adds only its margin",
                before + (410 / 4 / 20) * config().effectDosePerSecond.get(), dose(other));
        helper.succeed();
    }

    /** The accumulated dose never goes above max_dose, whatever the source. */
    @GameTest(template = STRUCTURE)
    public void doseIsCappedAtMaxDose(GameTestHelper helper) {
        Pig pig = helper.spawn(EntityType.PIG, PIG_POS);
        double max = config().maxDose.get();
        RadiationCapability.addDosePacket(pig, max * 3);
        assertClose(helper, "packet capped", max, dose(pig));

        RadiationCapability.applyContactRate(pig, 1000, net.nuclearteam.createnuclear.content.radiation.ContagionOrigin.URANIUM_FLUID);
        RadiationCapability.tickRadiation(pig);
        assertClose(helper, "gain capped", max, dose(pig));
        helper.succeed();
    }

    /** Once the decay delay is over, the dose goes down by decay_per_second / 20 per tick, never below 0. */
    @GameTest(template = STRUCTURE)
    public void doseDecaysAfterTheDelay(GameTestHelper helper) {
        Pig pig = helper.spawn(EntityType.PIG, PIG_POS);
        RadiationCapability.addDosePacket(pig, 5);
        RadiationCapability cap = pig.getData(CNAttachmentTypes.RADIATION);
        cap.setDecayDelay(0);

        RadiationCapability.tickRadiation(pig);
        assertClose(helper, "dose after one tick of decay", 5 - config().decayPerSecond.get() / 20.0, dose(pig));

        cap.setDose(1e-6);
        RadiationCapability.tickRadiation(pig);
        helper.assertTrue(dose(pig) == 0, "the dose must stop at 0, got " + dose(pig));
        helper.assertTrue(!pig.hasEffect(CNEffects.RADIATION), "no dose, no effect");
        helper.succeed();
    }

    /** Contagion from an entity stops at contagion_coefficient × the carrier's dose, and never restarts the decay delay there. */
    @GameTest(template = STRUCTURE)
    public void entityContagionIsCapped(GameTestHelper helper) {
        Pig carrier = helper.spawn(EntityType.PIG, PIG_POS);
        Pig target = helper.spawn(EntityType.PIG, PIG_POS.east(2));
        RadiationCapability.addDosePacket(carrier, 20);
        double cap = config().contagionCoefficient.get() * 20;

        RadiationCapability.applyEntityContagion(target, 4, carrier, 0);
        RadiationCapability data = target.getData(CNAttachmentTypes.RADIATION);
        data.setDose(cap - 1e-3); // just under the cap: one tick of gain would go above it

        RadiationCapability.tickRadiation(target);
        assertClose(helper, "dose clipped at the cap", cap, dose(target));

        data.setDecayDelay(3);
        RadiationCapability.tickRadiation(target);
        assertClose(helper, "no gain at the cap", cap, dose(target));
        helper.assertTrue(data.getDecayDelay() == 2, "the decay delay must keep running at the cap, got " + data.getDecayDelay());
        helper.succeed();
    }

    /** Resistance 1 (iodine) blocks every gain and hides the effect, but the dose stays and decays. */
    @GameTest(template = STRUCTURE)
    public void fullResistanceBlocksGainOnly(GameTestHelper helper) {
        Pig pig = helper.spawn(EntityType.PIG, PIG_POS);
        RadiationCapability.addDosePacket(pig, 5);
        pig.addEffect(new MobEffectInstance(CNEffects.IODINE, 200, 0));
        helper.assertTrue(RadiationCapability.getRadiationResistance(pig) >= 1.0, "iodine should give a resistance of 1");

        RadiationCapability.addDosePacket(pig, 50);
        assertClose(helper, "no gain at resistance 1", 5, dose(pig));

        pig.getData(CNAttachmentTypes.RADIATION).setDecayDelay(0);
        RadiationCapability.tickRadiation(pig);
        assertClose(helper, "decay at resistance 1", 5 - config().decayPerSecond.get() / 20.0, dose(pig));
        helper.assertTrue(!pig.hasEffect(CNEffects.RADIATION), "full protection: no Radiation effect while the dose decays");

        // Protection removed: the effect comes back from the remaining dose
        pig.removeEffect(CNEffects.IODINE);
        RadiationCapability.tickRadiation(pig);
        helper.assertTrue(pig.hasEffect(CNEffects.RADIATION), "without protection, the remaining dose gives the effect again");
        helper.succeed();
    }

    /** An irradiated entity is a source: strength and range grow with its level, the rate falls with the distance. */
    @GameTest(template = STRUCTURE)
    public void entitySourceFallsWithDistance(GameTestHelper helper) {
        int level = 4; // Radiation IV
        double strength = config().entitySourceStrengthPerLevel.get() * level;
        double range = config().entitySourceRangePerLevel.get() * level;
        helper.assertTrue(EntityRadiationSource.range(level) == range, "range = range_per_level × level");

        for (double d : new double[] {1, range / 2, range - 0.5}) {
            assertClose(helper, "rate at " + d, strength * GasTuning.ACTIVE.proximity.at(d, range), EntityRadiationSource.rateAt(level, d));
        }
        helper.assertTrue(EntityRadiationSource.rateAt(level, 1) > EntityRadiationSource.rateAt(level, range - 0.5),
                "the rate must fall with the distance");
        helper.assertTrue(EntityRadiationSource.rateAt(level, range + 0.5) == 0, "nothing beyond the range");
        helper.assertTrue(EntityRadiationSource.rateAt(0, 1) == 0, "no dose, no emission");
        helper.assertTrue(EntityRadiationSource.level(config().radiationLevel3.get()) == 4, "dose at the IV threshold = level 4");
        helper.succeed();
    }

    /** A carrier contaminates a neighbour in range, not one beyond its range (Radiation I: range_per_level blocks). */
    @GameTest(template = STRUCTURE, timeoutTicks = 100)
    public void carrierContaminatesOnlyInRange(GameTestHelper helper) {
        double range = config().entitySourceRangePerLevel.get(); // Radiation I
        helper.assertTrue(range > 2 && range < 5, "test layout expects a level I range between 2 and 5, got " + range);

        Pig carrier = helper.spawn(EntityType.PIG, new BlockPos(0, 2, 0));
        Pig near = helper.spawn(EntityType.PIG, new BlockPos(2, 2, 0));   // 2 blocks
        Pig far = helper.spawn(EntityType.PIG, new BlockPos(4, 2, 4));    // ~5.7 blocks
        for (Pig pig : new Pig[] {carrier, near, far}) pig.setNoAi(true);
        RadiationCapability.addDosePacket(carrier, 5); // Radiation I, kept during the decay delay

        helper.runAfterDelay(3 * EntityRadiationSource.EMISSION_INTERVAL, () -> {
            helper.assertTrue(dose(near) > 0, "the neighbour in range must be contaminated");
            helper.assertTrue(dose(near) <= config().contagionCoefficient.get() * dose(carrier) + DELTA,
                    "the neighbour stays under the contagion cap");
            helper.assertTrue(dose(far) == 0, "the pig beyond the range must not be contaminated, got " + dose(far));
            helper.succeed();
        });
    }

    /** Mutants (irradiated_immune) accumulate dose and emit, but never get the effect. */
    @GameTest(template = STRUCTURE)
    public void mutantAccumulatesWithoutEffect(GameTestHelper helper) {
        IrradiatedCow cow = helper.spawn(CNEntityType.IRRADIATED_COW.get(), PIG_POS);
        helper.assertFalse(RadiationCapability.isImmune(cow), "a mutant is not immune");
        helper.assertTrue(RadiationCapability.isAdapted(cow), "a mutant is adapted");

        double amount = config().radiationLevel2.get() + 1;
        RadiationCapability.addDosePacket(cow, amount);
        RadiationCapability.tickRadiation(cow);
        double dose = cow.getExistingData(CNAttachmentTypes.RADIATION).map(RadiationCapability::getDose).orElse(0D);
        assertClose(helper, "mutant dose", amount, dose);
        helper.assertTrue(!cow.hasEffect(CNEffects.RADIATION), "a mutant never gets the Radiation effect");
        helper.succeed();
    }

    /** Only living beings carry radiation: an armor stand never gets a dose, even next to a carrier. */
    @GameTest(template = STRUCTURE, timeoutTicks = 100)
    public void armorStandIsNeverIrradiated(GameTestHelper helper) {
        Pig carrier = helper.spawn(EntityType.PIG, PIG_POS);
        carrier.setNoAi(true);
        ArmorStand stand = helper.spawn(EntityType.ARMOR_STAND, PIG_POS.east(1));
        helper.assertTrue(RadiationCapability.isImmune(stand), "an armor stand is not alive");

        RadiationCapability.addDosePacket(carrier, config().radiationLevel3.get()); // Radiation IV, widest range
        RadiationCapability.addDosePacket(stand, 20);
        RadiationCapability.applyContactRate(stand, 10, net.nuclearteam.createnuclear.content.radiation.ContagionOrigin.URANIUM_FLUID);

        helper.runAfterDelay(3 * EntityRadiationSource.EMISSION_INTERVAL, () -> {
            helper.assertFalse(stand.hasData(CNAttachmentTypes.RADIATION), "no radiation data on an armor stand");
            helper.assertFalse(stand.hasEffect(CNEffects.RADIATION), "no Radiation effect on an armor stand");
            helper.succeed();
        });
    }
}
