package net.nuclearteam.createnuclear.content.radiation;

import net.nuclearteam.createnuclear.content.radiation.gas.GasTuning;
import org.junit.jupiter.api.Test;

import static net.nuclearteam.createnuclear.content.radiation.FalloutBlocking.PROPORTIONAL;
import static net.nuclearteam.createnuclear.content.radiation.FalloutBlocking.SHRINK;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests of the {@link FalloutBlocking} models: rate behind the walls of an explosion zone.
 * <p>
 * Plain JUnit, without starting the game: the models are pure computations, and {@link GasTuning} reads no config.
 * Run with {@code ./gradlew test}.
 */
class FalloutBlockingTest {
    /** Default {@code explosion_zone_strength}. */
    private static final double STRENGTH = 25;
    private static final int RADIUS = 100;
    /** Blocking value of one stone block (data map). */
    private static final double STONE = 13.8;
    private static final double EPS = 1e-9;

    /** Rate of the zone without walls, as {@code IrradiatedZone.rateAt} computes it. */
    private static double rateAt(double distance) {
        return STRENGTH * GasTuning.ACTIVE.proximity.at(distance, RADIUS);
    }

    /** The game uses the proportional model. */
    @Test
    void activeIsProportional() {
        assertSame(PROPORTIONAL, FalloutBlocking.ACTIVE);
    }

    /** Without walls, both models give the rate of the zone unchanged. */
    @Test
    void noWallKeepsTheRate() {
        for (double distance : new double[]{0, 10, 45, 80, 100}) {
            double rate = rateAt(distance);
            assertEquals(rate, PROPORTIONAL.apply(rate, distance, RADIUS, STRENGTH, 0), EPS, "proportional at " + distance);
            assertEquals(rate, SHRINK.apply(rate, distance, RADIUS, STRENGTH, 0), EPS, "shrink at " + distance);
        }
    }

    /** One stone block removes 55% of the rate (13.8 / 25 = 0.552), the same share everywhere in the zone. */
    @Test
    void proportionalRemovesTheSameShareEverywhere() {
        double share = (STRENGTH - STONE) / STRENGTH;
        for (double distance : new double[]{0, 10, 45, 80, 100}) {
            double rate = rateAt(distance);
            assertEquals(rate * share, PROPORTIONAL.apply(rate, distance, RADIUS, STRENGTH, STONE), EPS, "at " + distance);
        }
    }

    /** Two stone blocks (27.6) exceed the strength: nothing left, for both models, never a negative rate. */
    @Test
    void blockingAtOrAboveStrengthStopsEverything() {
        double rate = rateAt(10);
        for (double blocked : new double[]{STRENGTH, 2 * STONE, 1000}) {
            assertEquals(0, PROPORTIONAL.apply(rate, 10, RADIUS, STRENGTH, blocked), EPS, "proportional, blocked " + blocked);
            assertEquals(0, SHRINK.apply(rate, 10, RADIUS, STRENGTH, blocked), EPS, "shrink, blocked " + blocked);
        }
    }

    /** Behind one stone block, the shrink model leaves nothing beyond R' = 100 × 11.2 / 25 = 44.8 blocks. */
    @Test
    void shrinkMakesTheOuterPartSafe() {
        assertEquals(0, SHRINK.apply(rateAt(45), 45, RADIUS, STRENGTH, STONE), EPS, "just beyond R'");
        assertEquals(0, SHRINK.apply(rateAt(80), 80, RADIUS, STRENGTH, STONE), EPS, "far beyond R'");
        double inside = SHRINK.apply(rateAt(40), 40, RADIUS, STRENGTH, STONE);
        assertTrue(inside > 0, "inside R': some rate left");
    }

    /** A wall never raises the rate: at most the rate without walls, for any blocking and distance. */
    @Test
    void wallNeverRaisesTheRate() {
        for (double distance = 0; distance <= RADIUS; distance += 5) {
            double rate = rateAt(distance);
            for (double blocked = 0; blocked <= STRENGTH; blocked += 2.5) {
                assertTrue(PROPORTIONAL.apply(rate, distance, RADIUS, STRENGTH, blocked) <= rate + EPS,
                        "proportional, d=" + distance + ", blocked=" + blocked);
                assertTrue(SHRINK.apply(rate, distance, RADIUS, STRENGTH, blocked) <= rate + EPS,
                        "shrink, d=" + distance + ", blocked=" + blocked);
            }
        }
    }

    /** A zone with no strength gives nothing, whatever the walls. */
    @Test
    void zeroStrengthGivesNothing() {
        assertEquals(0, PROPORTIONAL.apply(0, 10, RADIUS, 0, 0), EPS);
        assertEquals(0, SHRINK.apply(0, 10, RADIUS, 0, 0), EPS);
    }
}
