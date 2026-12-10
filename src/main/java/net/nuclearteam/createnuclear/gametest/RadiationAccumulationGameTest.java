package net.nuclearteam.createnuclear.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.nuclearteam.createnuclear.CNAttachmentTypes;
import net.nuclearteam.createnuclear.CNEffects;
import net.nuclearteam.createnuclear.CreateNuclear;
import net.nuclearteam.createnuclear.content.radiation.capability.RadiationCapability;
import net.nuclearteam.createnuclear.infrastructure.config.CNConfigs;
import net.nuclearteam.createnuclear.infrastructure.config.CRadiation;

/**
 * Coverage for the accumulation model ({@link RadiationCapability}, task 2 part 2): dose packets, conversion of an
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
        assertClose(helper, "dose from the potion", 45 * config().effectDosePerSecond.get(), dose(pig));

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

        RadiationCapability.applyEntityContagion(target, 4, carrier);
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
}
