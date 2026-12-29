package net.nuclearteam.createnuclear.content.equipment.geiger;

import org.junit.jupiter.api.Test;

import static net.nuclearteam.createnuclear.content.equipment.geiger.GeigerClientHandler.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests of {@link GeigerClientHandler#clicksPerSecond(double, double, double, double)}:
 * tier bounds, continuity from one tier to the next, and thresholds in the wrong order.
 * <p>
 * Plain JUnit, without starting the game: the thresholds are passed directly instead of read
 * from the server config. Run with {@code ./gradlew test}.
 */
class GeigerClientHandlerTest {
    /** Default thresholds of the server config (geiger_threshold_low/medium/high). */
    private static final double LOW = 0;
    private static final double MEDIUM = 15;
    private static final double HIGH = 40;

    /** Tolerance for exact values (bounds and midpoints of the tiers). */
    private static final double EPS = 1e-9;
    /** Small step around a bound: the rate must not jump across it. */
    private static final double STEP = 1e-6;

    /** Click rate with the default thresholds. */
    private static double rate(double exposure) {
        return clicksPerSecond(exposure, LOW, MEDIUM, HIGH);
    }

    /** Silence at or below the low threshold, and for a zero or negative reading. */
    @Test
    void silentAtOrBelowLow() {
        assertEquals(0, rate(0));
        assertEquals(0, rate(-5));
        assertEquals(0, clicksPerSecond(10, 10, 20, 30), "exactly on low");
        assertEquals(0, clicksPerSecond(5, 10, 20, 30), "below low");
    }

    /** Each tier starts at its own rate, and 100 % gives the maximum rate. */
    @Test
    void tierBounds() {
        assertEquals(RATE_LOW, rate(LOW + STEP), 1e-3, "just above low");
        assertEquals(RATE_MEDIUM, rate(MEDIUM), EPS);
        assertEquals(RATE_HIGH, rate(HIGH), EPS);
        assertEquals(RATE_MAX, rate(100), EPS);
    }

    /** Halfway through a tier gives the average of its two rates. */
    @Test
    void linearInsideEachTier() {
        assertEquals((RATE_LOW + RATE_MEDIUM) / 2, rate((LOW + MEDIUM) / 2), EPS);
        assertEquals((RATE_MEDIUM + RATE_HIGH) / 2, rate((MEDIUM + HIGH) / 2), EPS);
        assertEquals((RATE_HIGH + RATE_MAX) / 2, rate((HIGH + 100) / 2), EPS);
    }

    /** No jump when crossing the medium and high thresholds: the end of a tier meets the start of the next. */
    @Test
    void continuousBetweenTiers() {
        for (double bound : new double[]{MEDIUM, HIGH}) {
            assertEquals(rate(bound), rate(bound - STEP), 1e-3, "jump at " + bound);
        }
    }

    /** A reading above 100 % (not expected, but not forbidden) stays at the maximum rate. */
    @Test
    void cappedAbove100() {
        assertEquals(RATE_MAX, rate(150), EPS);
    }

    /**
     * Thresholds in the wrong order (medium < low, high < medium, all equal): the config does not
     * forbid them. The rate may jump, but it must stay a number in 0..RATE_MAX and never go down
     * when the reading rises.
     */
    @Test
    void misorderedThresholdsStayBoundedAndMonotonic() {
        double[][] configs = {
                {20, 10, 40},  // medium < low
                {0, 40, 15},   // high < medium
                {30, 20, 10},  // fully reversed
                {10, 10, 10},  // all equal
                {0, 0, 0},
                {100, 100, 100},
        };
        for (double[] c : configs) {
            String name = "low=" + c[0] + " medium=" + c[1] + " high=" + c[2];
            double previous = 0;
            for (double exposure = 0; exposure <= 100; exposure += 0.25) {
                double r = clicksPerSecond(exposure, c[0], c[1], c[2]);
                assertFalse(Double.isNaN(r), name + " NaN at " + exposure);
                assertTrue(r >= 0 && r <= RATE_MAX, name + " out of bounds at " + exposure + ": " + r);
                assertTrue(r >= previous - EPS, name + " goes down at " + exposure + ": " + previous + " -> " + r);
                previous = r;
            }
        }
    }
}
