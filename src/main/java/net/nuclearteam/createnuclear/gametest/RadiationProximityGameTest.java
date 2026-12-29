package net.nuclearteam.createnuclear.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.nuclearteam.createnuclear.CreateNuclear;
import net.nuclearteam.createnuclear.content.radiation.RadiationProximity;
import net.nuclearteam.createnuclear.content.radiation.gas.RadiationCloud;
import net.nuclearteam.createnuclear.content.radiation.gas.RadiationGasExposure;

/**
 * Coverage for the sigmoid proximity curve ({@link RadiationProximity}) and the gas rate built on it
 * ({@link RadiationCloud#concentrationAt}, {@link RadiationGasExposure#exposurePercent}).
 * <p>
 * Pure computations: no block is placed, the structure is only required by the GameTest framework.
 * Expected values: the reference table of the default curve, listed on {@link #defaultCurveMatchesReferenceTable}.
 */
@GameTestHolder(CreateNuclear.MOD_ID)
@PrefixGameTestTemplate(false)
public class RadiationProximityGameTest {
    private static final String STRUCTURE = "empty_platform";
    /** The reference table is rounded to 2 decimals. */
    private static final double TABLE_DELTA = 0.006;

    private static void assertClose(GameTestHelper helper, String what, double expected, double actual, double delta) {
        helper.assertTrue(Math.abs(expected - actual) <= delta,
                what + ": expected " + expected + " ± " + delta + ", got " + actual);
    }

    /** Reference table, range 10: 0.99 / 0.80 / 0.30 / 0.11 / 0.10 at 0 / 3 / 5 / 8 / 10 blocks. */
    @GameTest(template = STRUCTURE)
    public void defaultCurveMatchesReferenceTable(GameTestHelper helper) {
        RadiationProximity curve = RadiationProximity.DEFAULT;
        assertClose(helper, "d=0", 0.99, curve.at(0, 10), TABLE_DELTA);
        assertClose(helper, "d=3", 0.80, curve.at(3, 10), TABLE_DELTA);
        assertClose(helper, "d=5", 0.30, curve.at(5, 10), TABLE_DELTA);
        assertClose(helper, "d=8", 0.11, curve.at(8, 10), TABLE_DELTA);
        assertClose(helper, "d=10", 0.10, curve.at(10, 10), TABLE_DELTA);
        helper.succeed();
    }

    /** Edge = floor, 0 beyond the range, 0 without a range; never above 1. */
    @GameTest(template = STRUCTURE)
    public void curveBounds(GameTestHelper helper) {
        RadiationProximity curve = RadiationProximity.DEFAULT;
        helper.assertTrue(curve.at(10.01, 10) == 0, "beyond the range must give 0");
        helper.assertTrue(curve.at(0, 0) == 0, "range 0 must give 0");
        helper.assertTrue(curve.at(-1, 10) <= 1 && curve.at(-1, 10) == curve.at(0, 10), "negative distance = distance 0");
        assertClose(helper, "edge = floor", curve.floor(), curve.at(10, 10), 0.001);
        helper.succeed();
    }

    /** The share received never rises when moving away from the source. */
    @GameTest(template = STRUCTURE)
    public void curveDecreasesWithDistance(GameTestHelper helper) {
        RadiationProximity curve = RadiationProximity.DEFAULT;
        double previous = curve.at(0, 15);
        for (double d = 0.5; d <= 15; d += 0.5) {
            double current = curve.at(d, 15);
            helper.assertTrue(current <= previous, "curve rises at d=" + d + ": " + previous + " -> " + current);
            previous = current;
        }
        helper.succeed();
    }

    /** Gas rate = strength × proximity; 100 % exposure reached at the foot of a strength 15 source, capped above. */
    @GameTest(template = STRUCTURE)
    public void gasRateAndExposure(GameTestHelper helper) {
        int range = RadiationCloud.rangeFor(15);
        helper.assertTrue(range == 15, "strength 15 must reach 15 blocks, got " + range);
        assertClose(helper, "rate at 1 block", 14.8, RadiationCloud.concentrationAt(15, 1, range), 0.05);
        assertClose(helper, "rate at the edge", 1.5, RadiationCloud.concentrationAt(15, 15, range), 0.01);
        helper.assertTrue(RadiationCloud.concentrationAt(15, 16, range) == 0, "rate beyond the range must be 0");

        assertClose(helper, "exposure of the reference rate", 100.0,
                RadiationGasExposure.exposurePercent(RadiationGasExposure.REFERENCE_MAX_RATE), 1e-9);
        assertClose(helper, "exposure capped (sum mode)", 100.0, RadiationGasExposure.exposurePercent(40), 1e-9);
        helper.assertTrue(RadiationGasExposure.exposurePercent(0) == 0, "no rate, no exposure");
        helper.succeed();
    }
}
